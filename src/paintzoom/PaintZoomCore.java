package paintzoom;

import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import static java.lang.constant.ConstantDescs.CD_boolean;
import static java.lang.constant.ConstantDescs.CD_double;
import static java.lang.constant.ConstantDescs.CD_float;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_long;
import static java.lang.constant.ConstantDescs.CD_Object;
import static java.lang.constant.ConstantDescs.CD_String;
import static java.lang.constant.ConstantDescs.CD_void;

/**
 * Hot-reloadable transformer core loaded in a child-first URLClassLoader by PaintZoomAgent.
 */
public final class PaintZoomCore {

    private static final ClassDesc CD_HOOK = ClassDesc.of("paintzoom.PaintZoomHook");
    private static final ClassDesc CD_OVERLAY = ClassDesc.of("paintzoom.PaintZoomOverlay");
    private static final ClassDesc CD_PAN = ClassDesc.of("paintzoom.PaintZoomPan");
    private static final ClassDesc CD_MOUSE_EVENT = ClassDesc.ofInternalName("net/minecraft/client/input/MouseButtonEvent");
    private static final ClassDesc CD_GUI = ClassDesc.ofInternalName("net/minecraft/client/gui/GuiGraphicsExtractor");
    private static final ClassDesc CD_NATIVE_IMAGE = ClassDesc.ofInternalName("com/mojang/blaze3d/platform/NativeImage");
    private static final ClassDesc CD_DYN_TEX = ClassDesc.ofInternalName("net/minecraft/client/renderer/texture/DynamicTexture");
    private static final ClassDesc CD_ABS_TEX = ClassDesc.ofInternalName("net/minecraft/client/renderer/texture/AbstractTexture");
    private static final ClassDesc CD_TEX_MGR = ClassDesc.ofInternalName("net/minecraft/client/renderer/texture/TextureManager");
    private static final ClassDesc CD_MC = ClassDesc.ofInternalName("net/minecraft/client/Minecraft");
    private static final ClassDesc CD_WINDOW = ClassDesc.ofInternalName("com/mojang/blaze3d/platform/Window");
    private static final String BLOCK_BEHAVIOUR_INTERNAL = "net/minecraft/world/level/block/state/BlockBehaviour";
    private static final ClassDesc CD_RENDER_SHAPE = ClassDesc.ofInternalName("net/minecraft/world/level/block/RenderShape");
    private static final ClassDesc CD_BLOCK_ENTITY_STATE = ClassDesc.ofInternalName("net/minecraft/client/renderer/blockentity/state/BlockEntityRenderState");
    private static final ClassDesc CD_BLOCK_POS = ClassDesc.ofInternalName("net/minecraft/core/BlockPos");
    private static final ClassDesc CD_CLIENT_LEVEL = ClassDesc.ofInternalName("net/minecraft/client/multiplayer/ClientLevel");
    private static final ClassDesc CD_ID = ClassDesc.ofInternalName("net/minecraft/resources/Identifier");
    private static final ClassDesc CD_PIPELINES = ClassDesc.ofInternalName("net/minecraft/client/renderer/RenderPipelines");
    private static final ClassDesc CD_PIPELINE = ClassDesc.ofInternalName("com/mojang/blaze3d/pipeline/RenderPipeline");
    private static final ClassDesc CD_SUPPLIER = ClassDesc.of("java.util.function.Supplier");
    private static final ClassDesc CD_RUNNABLE = ClassDesc.of("java.lang.Runnable");
    private static final ClassDesc CD_MATH = ClassDesc.of("java.lang.Math");

    private volatile ClassFileTransformer transformer;
    private volatile PaintZoomMapper.Mappings mappings;

    public PaintZoomCore() {}

    public void install(Instrumentation inst) throws Exception {
        ensureClassBootstrapped(inst, "paintzoom.PaintZoomOverlay", "/paintzoom/PaintZoomOverlay.class", "paintzoom-overlay-cls-");
        ensureClassBootstrapped(inst, "paintzoom.PaintZoomPan", "/paintzoom/PaintZoomPan.class", "paintzoom-pan-cls-");

        PaintZoomMapper.Mappings resolved = PaintZoomMapper.resolveFromInstrumentation(inst);
        this.mappings = resolved;
        System.out.println("[PaintingZoom] Auto-mapped: " + resolved.toSummaryString());

        ClassFileTransformer t = new ClassFileTransformer() {
            @Override
            public byte[] transform(
                    Module module,
                    ClassLoader loader,
                    String className,
                    Class<?> classBeingRedefined,
                    ProtectionDomain protectionDomain,
                    byte[] classfileBuffer) {
                try {
                    if (resolved.cameraInternal.equals(className)) {
                        return transformCamera(classfileBuffer, classFileFor(loader), resolved);
                    }
                    if (resolved.screenInternal.equals(className)) {
                        return transformScreen(classfileBuffer, classFileFor(loader), resolved);
                    }
                    if (resolved.easelRendererInternal != null && resolved.easelRendererInternal.equals(className)) {
                        return transformEaselRenderer(classfileBuffer, classFileFor(loader), resolved);
                    }
                    if (resolved.easelBlockInternal != null && BLOCK_BEHAVIOUR_INTERNAL.equals(className)) {
                        return transformBlockBehaviour(classfileBuffer, classFileFor(loader), resolved);
                    }
                } catch (Throwable ex) {
                    PaintZoomAgent.logError("Transform error for " + className, ex);
                }
                return null;
            }
        };

        this.transformer = t;
        inst.addTransformer(t, true);
        Class<?>[] targets = findLoadedTargetClasses(inst, resolved);
        if (targets.length > 0) {
            inst.retransformClasses(targets);
        }
        System.out.println("[PaintingZoom] Core installed (retransformed " + targets.length + " classes).");
    }

    public void uninstall(Instrumentation inst) throws Exception {
        ClassFileTransformer t = this.transformer;
        PaintZoomMapper.Mappings m = this.mappings;
        this.transformer = null;
        this.mappings = null;
        if (t != null) {
            inst.removeTransformer(t);
        }
        Class<?>[] targets = (m != null) ? findLoadedTargetClasses(inst, m) : new Class<?>[0];
        if (targets.length > 0) {
            inst.retransformClasses(targets);
        }
        PaintZoomPan.reset();
        PaintZoomOverlay.clearCache();
        System.out.println("[PaintingZoom] Core uninstalled (restored " + targets.length + " classes).");
    }

    private static void ensureClassBootstrapped(
            Instrumentation inst,
            String dotName,
            String resourcePath,
            String tempPrefix) throws Exception {
        try {
            Class.forName(dotName, false, null);
            return;
        } catch (ClassNotFoundException ignored) {
        }
        String entryName = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
        try (InputStream is = PaintZoomCore.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                return;
            }
            byte[] bytes = is.readAllBytes();
            Path tmp = Files.createTempFile(tempPrefix, ".jar");
            tmp.toFile().deleteOnExit();
            try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(tmp))) {
                jos.putNextEntry(new JarEntry(entryName));
                jos.write(bytes);
                jos.closeEntry();
            }
            inst.appendToBootstrapClassLoaderSearch(new JarFile(tmp.toFile()));
        }
    }

    private static Class<?>[] findLoadedTargetClasses(Instrumentation inst, PaintZoomMapper.Mappings m) {
        List<Class<?>> toRetransform = new ArrayList<>();
        String cameraDot = m.cameraInternal.replace('/', '.');
        String screenDot = m.screenInternal.replace('/', '.');
        String easelDot = m.easelRendererInternal != null ? m.easelRendererInternal.replace('/', '.') : null;
        String blockBehaviourDot = m.easelBlockInternal != null ? BLOCK_BEHAVIOUR_INTERNAL.replace('/', '.') : null;
        for (Class<?> cls : inst.getAllLoadedClasses()) {
            String name = cls.getName();
            if ((cameraDot.equals(name)
                    || screenDot.equals(name)
                    || (easelDot != null && easelDot.equals(name))
                    || (blockBehaviourDot != null && blockBehaviourDot.equals(name)))
                    && inst.isModifiableClass(cls)) {
                toRetransform.add(cls);
            }
        }
        return toRetransform.toArray(new Class<?>[0]);
    }

    private static ClassFile classFileFor(ClassLoader loader) {
        if (loader == null) {
            return ClassFile.of();
        }
        ClassHierarchyResolver resolver = ClassHierarchyResolver.ofResourceParsing(loader)
                .orElse(ClassHierarchyResolver.defaultResolver())
                .cached();
        return ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(resolver));
    }

    public static byte[] transformBlockBehaviour(byte[] classBytes, ClassFile cf, PaintZoomMapper.Mappings m) {
        if (m.cdEaselBlock == null) {
            return null;
        }
        ClassModel cm = cf.parse(classBytes);
        return cf.transformClass(cm, (classBuilder, classElement) -> {
            if (!(classElement instanceof MethodModel mm)
                    || !"getRenderShape".equals(mm.methodName().stringValue())
                    || !"(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/RenderShape;"
                            .equals(mm.methodTypeSymbol().descriptorString())) {
                classBuilder.with(classElement);
                return;
            }
            classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                private boolean emitted = false;

                @Override
                public void accept(CodeBuilder code, CodeElement ce) {
                    if (!emitted) {
                        emitted = true;
                        Label normal = code.newLabel();
                        code.aload(0);
                        code.instanceOf(m.cdEaselBlock);
                        code.ifeq(normal);
                        code.invokestatic(CD_OVERLAY, "isHideEasel", MethodTypeDesc.of(CD_boolean));
                        code.ifeq(normal);
                        code.invokestatic(m.cdCamera, m.camIsActiveMethod, MethodTypeDesc.of(CD_boolean));
                        code.ifeq(normal);
                        code.getstatic(CD_RENDER_SHAPE, "INVISIBLE", CD_RENDER_SHAPE);
                        code.areturn();
                        code.labelBinding(normal);
                    }
                    code.with(ce);
                }
            })));
        });
    }

    public static byte[] transformEaselRenderer(byte[] classBytes, ClassFile cf, PaintZoomMapper.Mappings m) {
        ClassModel cm = cf.parse(classBytes);
        return cf.transformClass(cm, (classBuilder, classElement) -> {
            if (!(classElement instanceof MethodModel mm)) {
                classBuilder.with(classElement);
                return;
            }
            boolean hasSubmit = false;
            if (mm.code().isPresent()) {
                for (CodeElement ce : mm.code().get()) {
                    if (ce instanceof InvokeInstruction inv
                            && "net/minecraft/client/renderer/SubmitNodeCollector".equals(inv.owner().asInternalName())
                            && "submitBlockModel".equals(inv.name().stringValue())
                            && "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;Ljava/util/List;[IIII)V"
                                    .equals(inv.typeSymbol().descriptorString())) {
                        hasSubmit = true;
                        break;
                    }
                }
            }
            if (!hasSubmit) {
                classBuilder.with(mm);
                return;
            }
            classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                private boolean emittedEntry = false;

                @Override
                public void accept(CodeBuilder code, CodeElement ce) {
                    if (!emittedEntry) {
                        emittedEntry = true;
                        int hiddenSlot = code.allocateLocal(TypeKind.INT);
                        int lvlSlot = code.allocateLocal(TypeKind.REFERENCE);
                        int posSlot = code.allocateLocal(TypeKind.REFERENCE);
                        int sxSlot = code.allocateLocal(TypeKind.INT);
                        int sySlot = code.allocateLocal(TypeKind.INT);
                        int szSlot = code.allocateLocal(TypeKind.INT);
                        int syTopSlot = code.allocateLocal(TypeKind.INT);
                        Label skipDirty = code.newLabel();
                        Label notHidden = code.newLabel();
                        Label gotHidden = code.newLabel();

                        code.invokestatic(CD_OVERLAY, "isHideEasel", MethodTypeDesc.of(CD_boolean));
                        code.ifeq(notHidden);
                        code.invokestatic(m.cdCamera, m.camIsActiveMethod, MethodTypeDesc.of(CD_boolean));
                        code.goto_(gotHidden);
                        code.labelBinding(notHidden);
                        code.iconst_0();
                        code.labelBinding(gotHidden);
                        code.istore(hiddenSlot);

                        code.iload(hiddenSlot);
                        code.invokestatic(CD_OVERLAY, "consumeEaselHideChanged", MethodTypeDesc.of(CD_boolean, CD_boolean));
                        code.ifeq(skipDirty);

                        code.invokestatic(CD_MC, "getInstance", MethodTypeDesc.of(CD_MC));
                        code.getfield(CD_MC, "level", CD_CLIENT_LEVEL);
                        code.astore(lvlSlot);
                        code.aload(lvlSlot);
                        code.ifnull(skipDirty);

                        code.aload(1);
                        code.getfield(CD_BLOCK_ENTITY_STATE, "blockPos", CD_BLOCK_POS);
                        code.astore(posSlot);
                        code.aload(posSlot);
                        code.ifnull(skipDirty);

                        code.aload(posSlot);
                        code.invokevirtual(CD_BLOCK_POS, "getX", MethodTypeDesc.of(CD_int));
                        code.iconst_4();
                        code.ishr();
                        code.istore(sxSlot);

                        code.aload(posSlot);
                        code.invokevirtual(CD_BLOCK_POS, "getY", MethodTypeDesc.of(CD_int));
                        code.dup();
                        code.iconst_4();
                        code.ishr();
                        code.istore(sySlot);
                        code.iconst_1();
                        code.iadd();
                        code.iconst_4();
                        code.ishr();
                        code.istore(syTopSlot);

                        code.aload(posSlot);
                        code.invokevirtual(CD_BLOCK_POS, "getZ", MethodTypeDesc.of(CD_int));
                        code.iconst_4();
                        code.ishr();
                        code.istore(szSlot);

                        code.aload(lvlSlot);
                        code.iload(sxSlot);
                        code.iload(sySlot);
                        code.iload(szSlot);
                        code.invokevirtual(CD_CLIENT_LEVEL, "setSectionDirtyWithNeighbors", MethodTypeDesc.of(CD_void, CD_int, CD_int, CD_int));

                        code.iload(syTopSlot);
                        code.iload(sySlot);
                        code.if_icmpeq(skipDirty);
                        code.aload(lvlSlot);
                        code.iload(sxSlot);
                        code.iload(syTopSlot);
                        code.iload(szSlot);
                        code.invokevirtual(CD_CLIENT_LEVEL, "setSectionDirtyWithNeighbors", MethodTypeDesc.of(CD_void, CD_int, CD_int, CD_int));

                        code.labelBinding(skipDirty);
                    }

                    if (ce instanceof InvokeInstruction inv
                            && "net/minecraft/client/renderer/SubmitNodeCollector".equals(inv.owner().asInternalName())
                            && "submitBlockModel".equals(inv.name().stringValue())
                            && "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;Ljava/util/List;[IIII)V"
                                    .equals(inv.typeSymbol().descriptorString())) {
                        Label doDraw = code.newLabel();
                        Label done = code.newLabel();
                        code.invokestatic(CD_OVERLAY, "isHideEasel", MethodTypeDesc.of(CD_boolean));
                        code.ifeq(doDraw);
                        code.invokestatic(m.cdCamera, m.camIsActiveMethod, MethodTypeDesc.of(CD_boolean));
                        code.ifeq(doDraw);
                        for (int i = 0; i < 8; i++) {
                            code.pop();
                        }
                        code.goto_(done);
                        code.labelBinding(doDraw);
                        code.with(inv);
                        code.labelBinding(done);
                    } else {
                        code.with(ce);
                    }
                }
            })));
        });
    }

    public static byte[] transformCamera(byte[] classBytes, ClassFile cf, PaintZoomMapper.Mappings m) {
        ClassModel cm = cf.parse(classBytes);
        return cf.transformClass(cm, (classBuilder, classElement) -> {
            if (!(classElement instanceof MethodModel mm)) {
                classBuilder.with(classElement);
                return;
            }
            String name = mm.methodName().stringValue();
            String desc = mm.methodTypeSymbol().descriptorString();

            if (m.camEnterMethod.equals(name) && "(Lnet/minecraft/core/BlockPos;)V".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode((cb, ce) -> {
                    if (ce instanceof FieldInstruction fi
                            && fi.opcode() == Opcode.PUTSTATIC
                            && fi.owner().asInternalName().equals(m.cameraInternal)
                            && fi.name().stringValue().equals(m.camFovField)
                            && fi.typeSymbol().equals(CD_float)) {
                        cb.invokestatic(CD_PAN, "reset", MethodTypeDesc.of(CD_void));
                    }
                    cb.with(ce);
                }));
            } else if (m.camExitMethod.equals(name) && "()V".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                    private boolean emitted = false;

                    @Override
                    public void accept(CodeBuilder cb, CodeElement ce) {
                        if (!emitted) {
                            emitted = true;
                            cb.invokestatic(CD_PAN, "reset", MethodTypeDesc.of(CD_void));
                        }
                        cb.with(ce);
                    }
                })));
            } else if (m.camZoomStepMethod.equals(name) && "(I)V".equals(desc)) {
                classBuilder.transformMethod(mm, (mb, me) -> {
                    if (me instanceof CodeModel) {
                        mb.withCode(cb -> {
                            cb.invokestatic(m.cdCamera, m.camIsActiveMethod, MethodTypeDesc.of(CD_boolean));
                            Label done = cb.newLabel();
                            cb.ifeq(done);
                            cb.getstatic(m.cdCamera, m.camFovField, CD_float);
                            cb.iload(0);
                            cb.invokestatic(CD_PAN, "onZoomStep", MethodTypeDesc.of(CD_float, CD_float, CD_int));
                            cb.putstatic(m.cdCamera, m.camFovField, CD_float);
                            cb.labelBinding(done);
                            cb.return_();
                        });
                    } else {
                        mb.with(me);
                    }
                });
            } else if (m.camUnprojectMethod.equals(name) && m.camUnprojectDesc.equals(desc)) {
                String canvasPosInternal = m.cdCanvasPos.descriptorString()
                        .substring(1, m.cdCanvasPos.descriptorString().length() - 1);
                classBuilder.transformMethod(mm, MethodTransform.transformingCode((cb, ce) -> {
                    cb.with(ce);
                    if (ce instanceof InvokeInstruction inv
                            && inv.opcode() == Opcode.INVOKESPECIAL
                            && inv.owner().asInternalName().equals(canvasPosInternal)
                            && inv.name().stringValue().equals("<init>")) {
                        cb.dup();
                        cb.dup();
                        cb.invokevirtual(m.cdCanvasPos, "x", MethodTypeDesc.of(CD_float));
                        cb.swap();
                        cb.invokevirtual(m.cdCanvasPos, "y", MethodTypeDesc.of(CD_float));
                        cb.invokestatic(CD_PAN, "recordHoverCanvas32", MethodTypeDesc.of(CD_void, CD_float, CD_float));
                    }
                }));
            } else if (m.camComputePoseMethod.equals(name) && m.camComputePoseDesc.equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode((cb, ce) -> {
                    if (ce instanceof ConstantInstruction ci && ci.constantValue() instanceof Double d) {
                        if (d == 8.0d) {
                            cb.invokestatic(m.cdCamera, m.camGetFrameSizeMethod, MethodTypeDesc.of(m.cdFrameSize));
                            cb.invokevirtual(m.cdFrameSize, m.frameWidthMethod, MethodTypeDesc.of(CD_float));
                            cb.invokestatic(CD_PAN, "computeLocalX", MethodTypeDesc.of(CD_double, CD_float));
                            return;
                        }
                        if (d == 20.0d) {
                            cb.invokestatic(m.cdCamera, m.camGetFrameSizeMethod, MethodTypeDesc.of(m.cdFrameSize));
                            cb.invokevirtual(m.cdFrameSize, m.frameHeightMethod, MethodTypeDesc.of(CD_float));
                            cb.invokestatic(CD_PAN, "computeLocalY", MethodTypeDesc.of(CD_double, CD_float));
                            return;
                        }
                    }
                    cb.with(ce);
                }));
            } else {
                classBuilder.with(mm);
            }
        });
    }

    public static byte[] transformScreen(byte[] classBytes, ClassFile cf, PaintZoomMapper.Mappings m) {
        ClassModel cm = cf.parse(classBytes);

        ClassTransform methodTransforms = (classBuilder, classElement) -> {
            if (!(classElement instanceof MethodModel mm)) {
                classBuilder.with(classElement);
                return;
            }
            String name = mm.methodName().stringValue();
            String desc = mm.methodTypeSymbol().descriptorString();

            if ("mouseScrolled".equals(name) && "(DDDD)Z".equals(desc)) {
                classBuilder.transformMethod(mm, (mb, me) -> {
                    if (me instanceof CodeModel) {
                        mb.withCode(cb -> {
                            cb.dload(7);
                            cb.dconst_0();
                            cb.dcmpl();
                            Label retTrue = cb.newLabel();
                            cb.ifeq(retTrue);

                            cb.aload(0);
                            cb.getfield(m.cdScreen, m.textboxField1, m.cdTextbox);
                            cb.invokevirtual(m.cdTextbox, m.textboxIsFocusedMethod, MethodTypeDesc.of(CD_boolean));
                            cb.ifne(retTrue);

                            cb.aload(0);
                            cb.getfield(m.cdScreen, m.textboxField2, m.cdTextbox);
                            cb.invokevirtual(m.cdTextbox, m.textboxIsFocusedMethod, MethodTypeDesc.of(CD_boolean));
                            cb.ifne(retTrue);

                            cb.dload(7);
                            cb.dconst_0();
                            cb.dcmpl();
                            Label neg = cb.newLabel();
                            Label doZoom = cb.newLabel();
                            cb.ifle(neg);
                            cb.iconst_1();
                            cb.goto_(doZoom);
                            cb.labelBinding(neg);
                            cb.iconst_m1();
                            cb.labelBinding(doZoom);
                            cb.invokestatic(m.cdCamera, m.camZoomStepMethod, MethodTypeDesc.of(CD_void, CD_int));

                            cb.labelBinding(retTrue);
                            cb.iconst_1();
                            cb.ireturn();
                        });
                    } else {
                        mb.with(me);
                    }
                });
            } else if ("mouseClicked".equals(name)
                    && "(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                    private boolean injected = false;

                    @Override
                    public void accept(CodeBuilder cb, CodeElement ce) {
                        cb.with(ce);
                        if (!injected && ce instanceof StoreInstruction si
                                && si.opcode() == Opcode.DSTORE && si.slot() == 5) {
                            injected = true;
                            Label cont = cb.newLabel();
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "button", MethodTypeDesc.of(CD_int));
                            cb.iconst_1();
                            cb.if_icmpne(cont);

                            cb.aload(0);
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "x", MethodTypeDesc.of(CD_double));
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "y", MethodTypeDesc.of(CD_double));
                            cb.invokevirtual(m.cdScreen, m.screenIsOverUiMethod, MethodTypeDesc.of(CD_boolean, CD_double, CD_double));
                            cb.ifne(cont);

                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "x", MethodTypeDesc.of(CD_double));
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "y", MethodTypeDesc.of(CD_double));
                            cb.invokestatic(CD_PAN, "onRightPress", MethodTypeDesc.of(CD_void, CD_double, CD_double));
                            cb.iconst_1();
                            cb.ireturn();

                            cb.labelBinding(cont);
                        }
                    }
                })));
            } else if ("mouseDragged".equals(name)
                    && "(Lnet/minecraft/client/input/MouseButtonEvent;DD)Z".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                    private boolean injected = false;

                    @Override
                    public void accept(CodeBuilder cb, CodeElement ce) {
                        if (!injected) {
                            injected = true;
                            int tlSlot = cb.allocateLocal(TypeKind.REFERENCE);
                            int brSlot = cb.allocateLocal(TypeKind.REFERENCE);
                            Label notRight = cb.newLabel();
                            Label skipPan = cb.newLabel();

                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "button", MethodTypeDesc.of(CD_int));
                            cb.iconst_1();
                            cb.if_icmpne(notRight);

                            emitProject(cb, m, 0f, 0f, tlSlot);
                            emitProject(cb, m, 32f, 32f, brSlot);

                            cb.aload(tlSlot);
                            cb.ifnull(skipPan);
                            cb.aload(brSlot);
                            cb.ifnull(skipPan);

                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "x", MethodTypeDesc.of(CD_double));
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "y", MethodTypeDesc.of(CD_double));
                            cb.aload(brSlot);
                            cb.invokevirtual(m.cdScreenProj, "x", MethodTypeDesc.of(CD_double));
                            cb.aload(tlSlot);
                            cb.invokevirtual(m.cdScreenProj, "x", MethodTypeDesc.of(CD_double));
                            cb.dsub();
                            cb.aload(brSlot);
                            cb.invokevirtual(m.cdScreenProj, "y", MethodTypeDesc.of(CD_double));
                            cb.aload(tlSlot);
                            cb.invokevirtual(m.cdScreenProj, "y", MethodTypeDesc.of(CD_double));
                            cb.dsub();
                            cb.invokestatic(CD_PAN, "onRightDrag",
                                    MethodTypeDesc.of(CD_void, CD_double, CD_double, CD_double, CD_double));

                            cb.labelBinding(skipPan);
                            cb.aload(0);
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "x", MethodTypeDesc.of(CD_double));
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "y", MethodTypeDesc.of(CD_double));
                            cb.invokevirtual(m.cdScreen, m.screenUpdateHoverMethod,
                                    MethodTypeDesc.of(CD_void, CD_double, CD_double));
                            cb.iconst_1();
                            cb.ireturn();

                            cb.labelBinding(notRight);
                        }
                        cb.with(ce);
                    }
                })));
            } else if ("mouseReleased".equals(name)
                    && "(Lnet/minecraft/client/input/MouseButtonEvent;)Z".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                    private boolean injected = false;

                    @Override
                    public void accept(CodeBuilder cb, CodeElement ce) {
                        if (!injected) {
                            injected = true;
                            int cellSlot = cb.allocateLocal(TypeKind.REFERENCE);
                            int docSlot = cb.allocateLocal(TypeKind.REFERENCE);
                            int compSlot = cb.allocateLocal(TypeKind.REFERENCE);
                            int idxSlot = cb.allocateLocal(TypeKind.INT);
                            int colSlot = cb.allocateLocal(TypeKind.INT);
                            Label notRight = cb.newLabel();

                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "button", MethodTypeDesc.of(CD_int));
                            cb.iconst_1();
                            cb.if_icmpne(notRight);

                            cb.invokestatic(CD_PAN, "consumeQuickRightClick", MethodTypeDesc.of(CD_boolean));
                            cb.ifeq(notRight);

                            cb.aload(0);
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "x", MethodTypeDesc.of(CD_double));
                            cb.aload(1);
                            cb.invokevirtual(CD_MOUSE_EVENT, "y", MethodTypeDesc.of(CD_double));
                            cb.invokevirtual(m.cdScreen, m.screenCellAtMethod,
                                    MethodTypeDesc.of(CD_int.arrayType(), CD_double, CD_double));
                            cb.astore(cellSlot);
                            cb.aload(cellSlot);
                            cb.ifnull(notRight);

                            cb.aload(0);
                            cb.getfield(m.cdScreen, m.screenDocField, m.cdDoc);
                            cb.astore(docSlot);
                            cb.aload(docSlot);
                            cb.ifnull(notRight);

                            cb.aload(0);
                            cb.getfield(m.cdScreen, m.screenExportingField, CD_boolean);
                            cb.ifne(notRight);

                            cb.aload(0);
                            cb.getfield(m.cdScreen, m.screenCompositeField, CD_int.arrayType());
                            cb.astore(compSlot);
                            cb.aload(compSlot);
                            cb.ifnull(notRight);

                            cb.aload(cellSlot);
                            cb.iconst_1();
                            cb.iaload();
                            cb.aload(docSlot);
                            cb.invokevirtual(m.cdDoc, m.docWidthMethod, MethodTypeDesc.of(CD_int));
                            cb.imul();
                            cb.aload(cellSlot);
                            cb.iconst_0();
                            cb.iaload();
                            cb.iadd();
                            cb.istore(idxSlot);

                            cb.iload(idxSlot);
                            cb.iflt(notRight);
                            cb.iload(idxSlot);
                            cb.aload(compSlot);
                            cb.arraylength();
                            cb.if_icmpge(notRight);

                            cb.aload(compSlot);
                            cb.iload(idxSlot);
                            cb.iaload();
                            cb.istore(colSlot);
                            cb.iload(colSlot);
                            cb.ifle(notRight);

                            cb.aload(0);
                            cb.iload(colSlot);
                            cb.putfield(m.cdScreen, m.screenSelectedColorField, CD_int);

                            cb.labelBinding(notRight);
                        }
                        cb.with(ce);
                    }
                })));
            } else if (m.screenIsOverUiMethod.equals(name) && "(DD)Z".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode((cb, ce) -> {
                    cb.with(ce);
                    if (ce instanceof StoreInstruction si && si.opcode() == Opcode.DSTORE && si.slot() == 7) {
                        cb.dload(5);
                        cb.dload(7);
                        cb.invokestatic(CD_HOOK, "isOverGridButton", MethodTypeDesc.of(CD_boolean, CD_double, CD_double));
                        Label cont = cb.newLabel();
                        cb.ifeq(cont);
                        cb.iconst_1();
                        cb.ireturn();
                        cb.labelBinding(cont);
                    }
                }));
            } else if ("extractRenderState".equals(name)
                    && "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                    private int popCount = 0;

                    @Override
                    public void accept(CodeBuilder cb, CodeElement ce) {
                        if (ce instanceof InvokeInstruction inv) {
                            String owner = inv.owner().asInternalName();
                            String mName = inv.name().stringValue();
                            if ("net/minecraft/client/gui/GuiGraphicsExtractor".equals(owner)
                                    && "pose".equals(mName)) {
                                cb.pop();
                                emitDrawOverlay(cb, m);
                                emitDrawGrid(cb, m);
                                cb.aload(1);
                                cb.with(ce);
                                return;
                            }
                            if ("org/joml/Matrix3x2fStack".equals(owner) && "popMatrix".equals(mName)) {
                                popCount++;
                                if (popCount == 2) {
                                    cb.pop();
                                    cb.aload(0);
                                    cb.aload(1);
                                    cb.sipush(514);
                                    cb.bipush(30);
                                    cb.bipush(72);
                                    cb.bipush(20);
                                    cb.invokestatic(CD_HOOK, "gridLabel", MethodTypeDesc.of(CD_String));
                                    cb.iconst_1();
                                    cb.invokestatic(CD_HOOK, "gridToggleRunnable", MethodTypeDesc.of(CD_RUNNABLE));
                                    cb.dload(5);
                                    cb.dload(7);
                                    cb.invokestatic(CD_HOOK, "isGridEnabled", MethodTypeDesc.of(CD_boolean));
                                    cb.invokevirtual(
                                            m.cdScreen,
                                            m.screenDrawButtonMethod,
                                            MethodTypeDesc.of(
                                                    CD_void, CD_GUI, CD_int, CD_int, CD_int, CD_int,
                                                    CD_String, CD_boolean, CD_RUNNABLE, CD_double, CD_double, CD_boolean));
                                    cb.aload(9);
                                }
                            }
                        }
                        cb.with(ce);
                    }
                })));
            } else {
                classBuilder.with(mm);
            }
        };

        return cf.transformClass(cm, methodTransforms);
    }

    private static void emitDrawGrid(CodeBuilder code, PaintZoomMapper.Mappings m) {
        int docSlot = code.allocateLocal(TypeKind.REFERENCE);
        int tlSlot = code.allocateLocal(TypeKind.REFERENCE);
        int brSlot = code.allocateLocal(TypeKind.REFERENCE);
        int x0Slot = code.allocateLocal(TypeKind.DOUBLE);
        int x1Slot = code.allocateLocal(TypeKind.DOUBLE);
        int y0Slot = code.allocateLocal(TypeKind.DOUBLE);
        int y1Slot = code.allocateLocal(TypeKind.DOUBLE);
        int wSlot = code.allocateLocal(TypeKind.INT);
        int hSlot = code.allocateLocal(TypeKind.INT);
        int cellPxSlot = code.allocateLocal(TypeKind.DOUBLE);
        int stepSlot = code.allocateLocal(TypeKind.INT);
        int cx0Slot = code.allocateLocal(TypeKind.INT);
        int cy0Slot = code.allocateLocal(TypeKind.INT);
        int cx1Slot = code.allocateLocal(TypeKind.INT);
        int cy1Slot = code.allocateLocal(TypeKind.INT);
        int iSlot = code.allocateLocal(TypeKind.INT);
        int posSlot = code.allocateLocal(TypeKind.INT);
        int colorSlot = code.allocateLocal(TypeKind.INT);
        int cellPySlot = code.allocateLocal(TypeKind.DOUBLE);

        Label ret = code.newLabel();
        code.invokestatic(CD_HOOK, "isGridEnabled", MethodTypeDesc.of(CD_boolean));
        code.ifeq(ret);

        code.aload(0);
        code.getfield(m.cdScreen, m.screenDocField, m.cdDoc);
        code.astore(docSlot);
        code.aload(docSlot);
        code.ifnull(ret);

        emitProject(code, m, 0f, 0f, tlSlot);
        code.aload(tlSlot);
        code.ifnull(ret);

        emitProject(code, m, 32f, 32f, brSlot);
        code.aload(brSlot);
        code.ifnull(ret);

        emitAxisBounds(code, m, tlSlot, brSlot, "x", x0Slot, x1Slot);
        emitAxisBounds(code, m, tlSlot, brSlot, "y", y0Slot, y1Slot);

        code.aload(docSlot);
        code.invokevirtual(m.cdDoc, m.docWidthMethod, MethodTypeDesc.of(CD_int));
        code.istore(wSlot);
        code.aload(docSlot);
        code.invokevirtual(m.cdDoc, m.docHeightMethod, MethodTypeDesc.of(CD_int));
        code.istore(hSlot);
        code.iload(wSlot);
        code.ifle(ret);
        code.iload(hSlot);
        code.ifle(ret);

        code.dload(x1Slot);
        code.dload(x0Slot);
        code.dsub();
        code.iload(wSlot);
        code.i2d();
        code.ddiv();
        code.dstore(cellPxSlot);

        code.dload(y1Slot);
        code.dload(y0Slot);
        code.dsub();
        code.iload(hSlot);
        code.i2d();
        code.ddiv();
        code.dstore(cellPySlot);

        Label step2 = code.newLabel();
        Label step4 = code.newLabel();
        Label step8 = code.newLabel();
        Label stepDone = code.newLabel();
        code.dload(cellPxSlot);
        code.ldc(3.0d);
        code.dcmpg();
        code.iflt(step2);
        code.iconst_1();
        code.istore(stepSlot);
        code.goto_(stepDone);

        code.labelBinding(step2);
        code.dload(cellPxSlot);
        code.ldc(1.5d);
        code.dcmpg();
        code.iflt(step4);
        code.iconst_2();
        code.istore(stepSlot);
        code.goto_(stepDone);

        code.labelBinding(step4);
        code.dload(cellPxSlot);
        code.ldc(0.75d);
        code.dcmpg();
        code.iflt(step8);
        code.iconst_4();
        code.istore(stepSlot);
        code.goto_(stepDone);

        code.labelBinding(step8);
        code.bipush(8);
        code.istore(stepSlot);

        code.labelBinding(stepDone);

        code.iconst_0();
        code.dload(x0Slot);
        code.invokestatic(CD_MATH, "floor", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(cx0Slot);

        code.iconst_0();
        code.dload(y0Slot);
        code.invokestatic(CD_MATH, "floor", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(cy0Slot);

        code.aload(0);
        code.getfield(m.cdScreen, "width", CD_int);
        code.dload(x1Slot);
        code.invokestatic(CD_MATH, "ceil", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(cx1Slot);

        code.aload(0);
        code.getfield(m.cdScreen, "height", CD_int);
        code.dload(y1Slot);
        code.invokestatic(CD_MATH, "ceil", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(cy1Slot);

        code.iconst_0();
        code.istore(iSlot);
        Label vLoop = code.newLabel();
        Label vEnd = code.newLabel();
        Label vNext = code.newLabel();
        code.labelBinding(vLoop);
        code.iload(iSlot);
        code.iload(wSlot);
        code.if_icmpgt(vEnd);

        code.dload(x0Slot);
        code.dload(cellPxSlot);
        code.iload(iSlot);
        code.i2d();
        code.dmul();
        code.dadd();
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.istore(posSlot);

        code.iload(posSlot);
        code.iflt(vNext);
        code.iload(posSlot);
        code.aload(0);
        code.getfield(m.cdScreen, "width", CD_int);
        code.if_icmpge(vNext);

        emitGridLineColor(code, iSlot, colorSlot);

        code.aload(1);
        code.iload(posSlot);
        code.iload(cy0Slot);
        code.iload(posSlot);
        code.iconst_1();
        code.iadd();
        code.iload(cy1Slot);
        code.iload(colorSlot);
        code.invokevirtual(CD_GUI, "fill", MethodTypeDesc.of(CD_void, CD_int, CD_int, CD_int, CD_int, CD_int));

        code.labelBinding(vNext);
        code.iload(iSlot);
        code.iload(stepSlot);
        code.iadd();
        code.istore(iSlot);
        code.goto_(vLoop);
        code.labelBinding(vEnd);

        code.iconst_0();
        code.istore(iSlot);
        Label hLoop = code.newLabel();
        Label hEnd = code.newLabel();
        Label hNext = code.newLabel();
        code.labelBinding(hLoop);
        code.iload(iSlot);
        code.iload(hSlot);
        code.if_icmpgt(hEnd);

        code.dload(y0Slot);
        code.dload(cellPySlot);
        code.iload(iSlot);
        code.i2d();
        code.dmul();
        code.dadd();
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.istore(posSlot);

        code.iload(posSlot);
        code.iflt(hNext);
        code.iload(posSlot);
        code.aload(0);
        code.getfield(m.cdScreen, "height", CD_int);
        code.if_icmpge(hNext);

        emitGridLineColor(code, iSlot, colorSlot);

        code.aload(1);
        code.iload(cx0Slot);
        code.iload(posSlot);
        code.iload(cx1Slot);
        code.iload(posSlot);
        code.iconst_1();
        code.iadd();
        code.iload(colorSlot);
        code.invokevirtual(CD_GUI, "fill", MethodTypeDesc.of(CD_void, CD_int, CD_int, CD_int, CD_int, CD_int));

        code.labelBinding(hNext);
        code.iload(iSlot);
        code.iload(stepSlot);
        code.iadd();
        code.istore(iSlot);
        code.goto_(hLoop);
        code.labelBinding(hEnd);

        code.labelBinding(ret);
    }

    private static void emitDrawOverlay(CodeBuilder code, PaintZoomMapper.Mappings m) {
        int owSlot = code.allocateLocal(TypeKind.INT);
        int ohSlot = code.allocateLocal(TypeKind.INT);
        int verSlot = code.allocateLocal(TypeKind.INT);
        int pxSlot = code.allocateLocal(TypeKind.REFERENCE);
        int texSlot = code.allocateLocal(TypeKind.REFERENCE);
        int imgSlot = code.allocateLocal(TypeKind.REFERENCE);
        int idSlot = code.allocateLocal(TypeKind.REFERENCE);
        int ySlot = code.allocateLocal(TypeKind.INT);
        int xSlot = code.allocateLocal(TypeKind.INT);
        int rowOffSlot = code.allocateLocal(TypeKind.INT);
        int tlSlot = code.allocateLocal(TypeKind.REFERENCE);
        int brSlot = code.allocateLocal(TypeKind.REFERENCE);
        int x0Slot = code.allocateLocal(TypeKind.DOUBLE);
        int x1Slot = code.allocateLocal(TypeKind.DOUBLE);
        int y0Slot = code.allocateLocal(TypeKind.DOUBLE);
        int y1Slot = code.allocateLocal(TypeKind.DOUBLE);
        int ix0Slot = code.allocateLocal(TypeKind.INT);
        int iy0Slot = code.allocateLocal(TypeKind.INT);
        int drawWSlot = code.allocateLocal(TypeKind.INT);
        int drawHSlot = code.allocateLocal(TypeKind.INT);

        Label ret = code.newLabel();
        // Release cleared overlay texture on render thread if pending
        int relSlot = code.allocateLocal(TypeKind.REFERENCE);
        Label noRelease = code.newLabel();
        code.invokestatic(CD_OVERLAY, "consumePendingReleaseId", MethodTypeDesc.of(CD_Object));
        code.astore(relSlot);
        code.aload(relSlot);
        code.ifnull(noRelease);
        code.invokestatic(CD_MC, "getInstance", MethodTypeDesc.of(CD_MC));
        code.invokevirtual(CD_MC, "getTextureManager", MethodTypeDesc.of(CD_TEX_MGR));
        code.aload(relSlot);
        code.checkcast(CD_ID);
        code.invokevirtual(CD_TEX_MGR, "release", MethodTypeDesc.of(CD_void, CD_ID));
        code.labelBinding(noRelease);

        code.invokestatic(CD_OVERLAY, "isActive", MethodTypeDesc.of(CD_boolean));
        code.ifeq(ret);

        code.invokestatic(CD_OVERLAY, "getWidth", MethodTypeDesc.of(CD_int));
        code.istore(owSlot);
        code.invokestatic(CD_OVERLAY, "getHeight", MethodTypeDesc.of(CD_int));
        code.istore(ohSlot);
        code.iload(owSlot);
        code.ifle(ret);
        code.iload(ohSlot);
        code.ifle(ret);

        // Check if texture upload is needed (including live canvas Color Check comparison)
        int compSlot = code.allocateLocal(TypeKind.REFERENCE);
        int docSlot = code.allocateLocal(TypeKind.REFERENCE);
        int docColorsSlot = code.allocateLocal(TypeKind.REFERENCE);
        int dwSlot = code.allocateLocal(TypeKind.INT);
        int dhSlot = code.allocateLocal(TypeKind.INT);
        Label hasDoc = code.newLabel();
        Label gotDocDims = code.newLabel();

        code.aload(0);
        code.getfield(m.cdScreen, m.screenCompositeField, CD_int.arrayType());
        code.astore(compSlot);

        code.aload(0);
        code.getfield(m.cdScreen, m.screenDocField, m.cdDoc);
        code.astore(docSlot);
        code.aload(docSlot);
        code.ifnonnull(hasDoc);
        code.aconst_null();
        code.astore(docColorsSlot);
        code.iconst_0();
        code.istore(dwSlot);
        code.iconst_0();
        code.istore(dhSlot);
        code.goto_(gotDocDims);

        code.labelBinding(hasDoc);
        code.aload(docSlot);
        code.invokevirtual(m.cdDoc, m.docColorsMethod, MethodTypeDesc.of(CD_int.arrayType()));
        code.astore(docColorsSlot);
        code.aload(docSlot);
        code.invokevirtual(m.cdDoc, m.docWidthMethod, MethodTypeDesc.of(CD_int));
        code.istore(dwSlot);
        code.aload(docSlot);
        code.invokevirtual(m.cdDoc, m.docHeightMethod, MethodTypeDesc.of(CD_int));
        code.istore(dhSlot);

        code.labelBinding(gotDocDims);
        code.aload(compSlot);
        code.aload(docColorsSlot);
        code.iload(dwSlot);
        code.iload(dhSlot);
        code.invokestatic(CD_OVERLAY, "updateRenderPixels",
                MethodTypeDesc.of(CD_int, CD_int.arrayType(), CD_int.arrayType(), CD_int, CD_int));
        code.istore(verSlot);

        // Project (0f, 0f) and (32f, 32f) first so stream-proof mode skips texture upload & gui.blit entirely
        emitProject(code, m, 0f, 0f, tlSlot);
        code.aload(tlSlot);
        code.ifnull(ret);

        emitProject(code, m, 32f, 32f, brSlot);
        code.aload(brSlot);
        code.ifnull(ret);

        emitAxisBounds(code, m, tlSlot, brSlot, "x", x0Slot, x1Slot);
        emitAxisBounds(code, m, tlSlot, brSlot, "y", y0Slot, y1Slot);

        code.dload(x0Slot);
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.istore(ix0Slot);

        code.dload(y0Slot);
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.istore(iy0Slot);

        code.dload(x1Slot);
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.iload(ix0Slot);
        code.isub();
        code.istore(drawWSlot);

        code.dload(y1Slot);
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.iload(iy0Slot);
        code.isub();
        code.istore(drawHSlot);

        code.iload(drawWSlot);
        code.ifle(ret);
        code.iload(drawHSlot);
        code.ifle(ret);

        Label normalDraw = code.newLabel();
        int winSlot = code.allocateLocal(TypeKind.REFERENCE);
        int scaleSlot = code.allocateLocal(TypeKind.INT);
        code.invokestatic(CD_OVERLAY, "isStreamProof", MethodTypeDesc.of(CD_boolean));
        code.ifeq(normalDraw);

        code.invokestatic(CD_MC, "getInstance", MethodTypeDesc.of(CD_MC));
        code.invokevirtual(CD_MC, "getWindow", MethodTypeDesc.of(CD_WINDOW));
        code.astore(winSlot);
        code.aload(winSlot);
        code.invokevirtual(CD_WINDOW, "getGuiScale", MethodTypeDesc.of(CD_int));
        code.istore(scaleSlot);

        code.iconst_1();
        code.aload(winSlot);
        code.invokevirtual(CD_WINDOW, "getX", MethodTypeDesc.of(CD_int));
        code.iload(ix0Slot);
        code.iload(scaleSlot);
        code.imul();
        code.iadd();
        code.aload(winSlot);
        code.invokevirtual(CD_WINDOW, "getY", MethodTypeDesc.of(CD_int));
        code.iload(iy0Slot);
        code.iload(scaleSlot);
        code.imul();
        code.iadd();
        code.iload(drawWSlot);
        code.iload(scaleSlot);
        code.imul();
        code.iload(drawHSlot);
        code.iload(scaleSlot);
        code.imul();
        code.invokestatic(CD_OVERLAY, "publishCanvasRect",
                MethodTypeDesc.of(CD_void, CD_boolean, CD_int, CD_int, CD_int, CD_int));
        code.goto_(ret);

        code.labelBinding(normalDraw);
        Label needUpload = code.newLabel();
        Label textureReady = code.newLabel();

        code.iload(verSlot);
        code.invokestatic(CD_OVERLAY, "getUploadedVersion", MethodTypeDesc.of(CD_int));
        code.if_icmpne(needUpload);
        code.invokestatic(CD_OVERLAY, "getTextureId", MethodTypeDesc.of(CD_Object));
        code.ifnonnull(textureReady);

        code.labelBinding(needUpload);
        code.invokestatic(CD_OVERLAY, "getRenderPixels", MethodTypeDesc.of(CD_int.arrayType()));
        code.astore(pxSlot);
        code.aload(pxSlot);
        code.ifnull(ret);

        // DynamicTexture tex = new DynamicTexture(PaintZoomOverlay.labelSupplier(), ow, oh, false);
        code.new_(CD_DYN_TEX);
        code.dup();
        code.invokestatic(CD_OVERLAY, "labelSupplier", MethodTypeDesc.of(CD_SUPPLIER));
        code.iload(owSlot);
        code.iload(ohSlot);
        code.iconst_0();
        code.invokespecial(CD_DYN_TEX, "<init>", MethodTypeDesc.of(CD_void, CD_SUPPLIER, CD_int, CD_int, CD_boolean));
        code.astore(texSlot);

        // NativeImage img = tex.getPixels();
        code.aload(texSlot);
        code.invokevirtual(CD_DYN_TEX, "getPixels", MethodTypeDesc.of(CD_NATIVE_IMAGE));
        code.astore(imgSlot);

        // Fill NativeImage pixels
        code.iconst_0();
        code.istore(ySlot);
        Label yLoop = code.newLabel();
        Label yEnd = code.newLabel();
        code.labelBinding(yLoop);
        code.iload(ySlot);
        code.iload(ohSlot);
        code.if_icmpge(yEnd);

        code.iload(ySlot);
        code.iload(owSlot);
        code.imul();
        code.istore(rowOffSlot);

        code.iconst_0();
        code.istore(xSlot);
        Label xLoop = code.newLabel();
        Label xEnd = code.newLabel();
        code.labelBinding(xLoop);
        code.iload(xSlot);
        code.iload(owSlot);
        code.if_icmpge(xEnd);

        code.aload(imgSlot);
        code.iload(xSlot);
        code.iload(ySlot);
        code.aload(pxSlot);
        code.iload(rowOffSlot);
        code.iload(xSlot);
        code.iadd();
        code.iaload();
        code.invokevirtual(CD_NATIVE_IMAGE, "setPixel", MethodTypeDesc.of(CD_void, CD_int, CD_int, CD_int));

        code.iinc(xSlot, 1);
        code.goto_(xLoop);
        code.labelBinding(xEnd);

        code.iinc(ySlot, 1);
        code.goto_(yLoop);
        code.labelBinding(yEnd);

        // tex.upload();
        code.aload(texSlot);
        code.invokevirtual(CD_DYN_TEX, "upload", MethodTypeDesc.of(CD_void));

        // id = Identifier.fromNamespaceAndPath("minecraft", "paintzoom_overlay");
        code.ldc("minecraft");
        code.ldc("paintzoom_overlay");
        code.invokestatic(CD_ID, "fromNamespaceAndPath", MethodTypeDesc.of(CD_ID, CD_String, CD_String));
        code.astore(idSlot);

        // Minecraft.getInstance().getTextureManager().register(id, tex);
        code.invokestatic(CD_MC, "getInstance", MethodTypeDesc.of(CD_MC));
        code.invokevirtual(CD_MC, "getTextureManager", MethodTypeDesc.of(CD_TEX_MGR));
        code.aload(idSlot);
        code.aload(texSlot);
        code.invokevirtual(CD_TEX_MGR, "register", MethodTypeDesc.of(CD_void, CD_ID, CD_ABS_TEX));

        // PaintZoomOverlay.markUploaded(ver, id);
        code.iload(verSlot);
        code.aload(idSlot);
        code.invokestatic(CD_OVERLAY, "markUploaded", MethodTypeDesc.of(CD_void, CD_int, CD_Object));

        code.labelBinding(textureReady);
        // gui.blit(RenderPipelines.GUI_TEXTURED, (Identifier) PaintZoomOverlay.getTextureId(),
        //          ix0, iy0, 0f, 0f, drawW, drawH, ow, oh, ow, oh, PaintZoomOverlay.getTintArgb());
        code.aload(1);
        code.getstatic(CD_PIPELINES, "GUI_TEXTURED", CD_PIPELINE);
        code.invokestatic(CD_OVERLAY, "getTextureId", MethodTypeDesc.of(CD_Object));
        code.checkcast(CD_ID);
        code.iload(ix0Slot);
        code.iload(iy0Slot);
        code.fconst_0();
        code.fconst_0();
        code.iload(drawWSlot);
        code.iload(drawHSlot);
        code.iload(owSlot);
        code.iload(ohSlot);
        code.iload(owSlot);
        code.iload(ohSlot);
        code.invokestatic(CD_OVERLAY, "getTintArgb", MethodTypeDesc.of(CD_int));
        code.invokevirtual(CD_GUI, "blit", MethodTypeDesc.of(
                CD_void, CD_PIPELINE, CD_ID, CD_int, CD_int, CD_float, CD_float,
                CD_int, CD_int, CD_int, CD_int, CD_int, CD_int, CD_int));

        code.labelBinding(ret);
    }

    private static void emitProject(CodeBuilder code, PaintZoomMapper.Mappings m, float canvasX, float canvasY, int destSlot) {
        if (canvasX == 0f) {
            code.fconst_0();
        } else {
            code.ldc(canvasX);
        }
        if (canvasY == 0f) {
            code.fconst_0();
        } else {
            code.ldc(canvasY);
        }
        code.aload(0);
        code.getfield(m.cdScreen, "width", CD_int);
        code.aload(0);
        code.getfield(m.cdScreen, "height", CD_int);
        code.invokestatic(m.cdCamera, m.camProjectMethod,
                MethodTypeDesc.of(m.cdScreenProj, CD_float, CD_float, CD_int, CD_int));
        code.astore(destSlot);
    }

    private static void emitAxisBounds(
            CodeBuilder code,
            PaintZoomMapper.Mappings m,
            int tlSlot,
            int brSlot,
            String axis,
            int minSlot,
            int maxSlot) {
        MethodTypeDesc component = MethodTypeDesc.of(CD_double);
        MethodTypeDesc minMax = MethodTypeDesc.of(CD_double, CD_double, CD_double);
        code.aload(tlSlot);
        code.invokevirtual(m.cdScreenProj, axis, component);
        code.aload(brSlot);
        code.invokevirtual(m.cdScreenProj, axis, component);
        code.invokestatic(CD_MATH, "min", minMax);
        code.dstore(minSlot);

        code.aload(tlSlot);
        code.invokevirtual(m.cdScreenProj, axis, component);
        code.aload(brSlot);
        code.invokevirtual(m.cdScreenProj, axis, component);
        code.invokestatic(CD_MATH, "max", minMax);
        code.dstore(maxSlot);
    }

    private static void emitGridLineColor(CodeBuilder code, int indexSlot, int colorSlot) {
        Label major = code.newLabel();
        Label done = code.newLabel();
        code.iload(indexSlot);
        code.bipush(8);
        code.irem();
        code.ifeq(major);
        code.ldc(0x2CFFFFFF);
        code.goto_(done);
        code.labelBinding(major);
        code.ldc(0x55FFFFFF);
        code.labelBinding(done);
        code.istore(colorSlot);
    }
}
