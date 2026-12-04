package paintzoom;

import java.lang.classfile.ClassElement;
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
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.List;

import static java.lang.constant.ConstantDescs.CD_boolean;
import static java.lang.constant.ConstantDescs.CD_double;
import static java.lang.constant.ConstantDescs.CD_float;
import static java.lang.constant.ConstantDescs.CD_int;
import static java.lang.constant.ConstantDescs.CD_long;
import static java.lang.constant.ConstantDescs.CD_String;
import static java.lang.constant.ConstantDescs.CD_void;

/**
 * Hot-reloadable transformer core loaded in a child-first URLClassLoader by PaintZoomAgent.
 */
public final class PaintZoomCore {

    public static final String CAMERA_INTERNAL = "com/cxrpss/saomod/q/mdljwmqjytevtptk";
    public static final String SCREEN_INTERNAL = "com/cxrpss/saomod/q/vcztypmjilijrnwo";

    private static final ClassDesc CD_HOOK = ClassDesc.of("paintzoom.PaintZoomHook");
    private static final ClassDesc CD_CAMERA = ClassDesc.ofInternalName(CAMERA_INTERNAL);
    private static final ClassDesc CD_CANVAS_POS = ClassDesc.ofInternalName(CAMERA_INTERNAL + "$odybabcrevyrvbud");
    private static final ClassDesc CD_SCREEN_PROJ = ClassDesc.ofInternalName(CAMERA_INTERNAL + "$buqoqnuqgwanejqn");
    private static final ClassDesc CD_FRAME_SIZE = ClassDesc.ofInternalName("com/cxrpss/saomod/q/sjktqkuauquqqirk");
    private static final ClassDesc CD_SCREEN = ClassDesc.ofInternalName(SCREEN_INTERNAL);
    private static final ClassDesc CD_TEXTBOX = ClassDesc.ofInternalName("com/cxrpss/saomod/q/qaxsjypcprzjptam");
    private static final ClassDesc CD_DOC = ClassDesc.ofInternalName("com/cxrpss/saomod/q/kvxiaaqnsakcxrkx");
    private static final ClassDesc CD_GUI = ClassDesc.ofInternalName("net/minecraft/client/gui/GuiGraphicsExtractor");
    private static final ClassDesc CD_RUNNABLE = ClassDesc.of("java.lang.Runnable");
    private static final ClassDesc CD_MATH = ClassDesc.of("java.lang.Math");

    private volatile ClassFileTransformer transformer;

    public PaintZoomCore() {}

    public void install(Instrumentation inst) throws Exception {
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
                    if (CAMERA_INTERNAL.equals(className)) {
                        return transformCamera(classfileBuffer, classFileFor(loader));
                    }
                    if (SCREEN_INTERNAL.equals(className)) {
                        return transformScreen(classfileBuffer, classFileFor(loader));
                    }
                } catch (Throwable ex) {
                    PaintZoomAgent.logError("Transform error for " + className, ex);
                }
                return null;
            }
        };

        this.transformer = t;
        inst.addTransformer(t, true);
        Class<?>[] targets = findLoadedTargetClasses(inst);
        if (targets.length > 0) {
            inst.retransformClasses(targets);
        }
        System.out.println("[PaintingZoom] Core installed (retransformed " + targets.length + " classes).");
    }

    public void uninstall(Instrumentation inst) throws Exception {
        ClassFileTransformer t = this.transformer;
        this.transformer = null;
        if (t != null) {
            inst.removeTransformer(t);
        }
        Class<?>[] targets = findLoadedTargetClasses(inst);
        if (targets.length > 0) {
            inst.retransformClasses(targets);
        }
        PaintZoomHook.reset();
        System.out.println("[PaintingZoom] Core uninstalled (restored " + targets.length + " classes).");
    }

    private static Class<?>[] findLoadedTargetClasses(Instrumentation inst) {
        List<Class<?>> toRetransform = new ArrayList<>();
        String cameraDot = CAMERA_INTERNAL.replace('/', '.');
        String screenDot = SCREEN_INTERNAL.replace('/', '.');
        for (Class<?> cls : inst.getAllLoadedClasses()) {
            String name = cls.getName();
            if ((cameraDot.equals(name) || screenDot.equals(name)) && inst.isModifiableClass(cls)) {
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

    public static byte[] transformCamera(byte[] classBytes) {
        return transformCamera(classBytes, ClassFile.of());
    }

    public static byte[] transformCamera(byte[] classBytes, ClassFile cf) {
        ClassModel cm = cf.parse(classBytes);
        return cf.transformClass(cm, (classBuilder, classElement) -> {
            if (!(classElement instanceof MethodModel mm)) {
                classBuilder.with(classElement);
                return;
            }
            String name = mm.methodName().stringValue();
            String desc = mm.methodTypeSymbol().descriptorString();

            if ("odybabcrevyrvbud".equals(name) && "(Lnet/minecraft/core/BlockPos;)V".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode((cb, ce) -> {
                    if (ce instanceof FieldInstruction fi
                            && fi.opcode() == Opcode.PUTSTATIC
                            && fi.owner().asInternalName().equals(CAMERA_INTERNAL)
                            && fi.name().stringValue().equals("ksjtzziexaymfubt")
                            && fi.typeSymbol().equals(CD_float)) {
                        cb.invokestatic(CD_HOOK, "reset", MethodTypeDesc.of(CD_void));
                    }
                    cb.with(ce);
                }));
            } else if ("odybabcrevyrvbud".equals(name) && "()V".equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode(CodeTransform.ofStateful(() -> new CodeTransform() {
                    private boolean emitted = false;

                    @Override
                    public void accept(CodeBuilder cb, CodeElement ce) {
                        if (!emitted) {
                            emitted = true;
                            cb.invokestatic(CD_HOOK, "reset", MethodTypeDesc.of(CD_void));
                        }
                        cb.with(ce);
                    }
                })));
            } else if ("odybabcrevyrvbud".equals(name) && "(I)V".equals(desc)) {
                classBuilder.transformMethod(mm, (mb, me) -> {
                    if (me instanceof CodeModel) {
                        mb.withCode(cb -> {
                            cb.invokestatic(CD_CAMERA, "odybabcrevyrvbud", MethodTypeDesc.of(CD_boolean));
                            Label done = cb.newLabel();
                            cb.ifeq(done);
                            cb.getstatic(CD_CAMERA, "ksjtzziexaymfubt", CD_float);
                            cb.iload(0);
                            cb.invokestatic(CD_HOOK, "onZoomStep", MethodTypeDesc.of(CD_float, CD_float, CD_int));
                            cb.putstatic(CD_CAMERA, "ksjtzziexaymfubt", CD_float);
                            cb.labelBinding(done);
                            cb.return_();
                        });
                    } else {
                        mb.with(me);
                    }
                });
            } else if ("odybabcrevyrvbud".equals(name)
                    && ("(DDII)L" + CAMERA_INTERNAL + "$odybabcrevyrvbud;").equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode((cb, ce) -> {
                    cb.with(ce);
                    if (ce instanceof InvokeInstruction inv
                            && inv.opcode() == Opcode.INVOKESPECIAL
                            && inv.owner().asInternalName().equals(CAMERA_INTERNAL + "$odybabcrevyrvbud")
                            && inv.name().stringValue().equals("<init>")) {
                        cb.dup();
                        cb.dup();
                        cb.invokevirtual(CD_CANVAS_POS, "x", MethodTypeDesc.of(CD_float));
                        cb.swap();
                        cb.invokevirtual(CD_CANVAS_POS, "y", MethodTypeDesc.of(CD_float));
                        cb.invokestatic(CD_HOOK, "recordHoverCanvas32", MethodTypeDesc.of(CD_void, CD_float, CD_float));
                    }
                }));
            } else if ("odybabcrevyrvbud".equals(name)
                    && ("(F)L" + CAMERA_INTERNAL + "$ksjtzziexaymfubt;").equals(desc)) {
                classBuilder.transformMethod(mm, MethodTransform.transformingCode((cb, ce) -> {
                    if (ce instanceof ConstantInstruction ci && ci.constantValue() instanceof Double d) {
                        if (d == 8.0d) {
                            cb.invokestatic(CD_CAMERA, "odybabcrevyrvbud", MethodTypeDesc.of(CD_FRAME_SIZE));
                            cb.invokevirtual(CD_FRAME_SIZE, "buqoqnuqgwanejqn", MethodTypeDesc.of(CD_float));
                            cb.invokestatic(CD_HOOK, "computeLocalX", MethodTypeDesc.of(CD_double, CD_float));
                            return;
                        }
                        if (d == 20.0d) {
                            cb.invokestatic(CD_CAMERA, "odybabcrevyrvbud", MethodTypeDesc.of(CD_FRAME_SIZE));
                            cb.invokevirtual(CD_FRAME_SIZE, "ghcceebthnwjdiir", MethodTypeDesc.of(CD_float));
                            cb.invokestatic(CD_HOOK, "computeLocalY", MethodTypeDesc.of(CD_double, CD_float));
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

    public static byte[] transformScreen(byte[] classBytes) {
        return transformScreen(classBytes, ClassFile.of());
    }

    public static byte[] transformScreen(byte[] classBytes, ClassFile cf) {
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
                            cb.getfield(CD_SCREEN, "odybabcrevyrvbud", CD_TEXTBOX);
                            cb.invokevirtual(CD_TEXTBOX, "odybabcrevyrvbud", MethodTypeDesc.of(CD_boolean));
                            cb.ifne(retTrue);

                            cb.aload(0);
                            cb.getfield(CD_SCREEN, "ksjtzziexaymfubt", CD_TEXTBOX);
                            cb.invokevirtual(CD_TEXTBOX, "odybabcrevyrvbud", MethodTypeDesc.of(CD_boolean));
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
                            cb.invokestatic(CD_CAMERA, "odybabcrevyrvbud", MethodTypeDesc.of(CD_void, CD_int));

                            cb.labelBinding(retTrue);
                            cb.iconst_1();
                            cb.ireturn();
                        });
                    } else {
                        mb.with(me);
                    }
                });
            } else if ("odybabcrevyrvbud".equals(name) && "(DD)Z".equals(desc)) {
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
                                emitDrawOverlay(cb);
                                emitDrawGrid(cb);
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
                                            CD_SCREEN,
                                            "odybabcrevyrvbud",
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

    private static void emitDrawGrid(CodeBuilder code) {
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

        Label ret = code.newLabel();
        code.invokestatic(CD_HOOK, "isGridEnabled", MethodTypeDesc.of(CD_boolean));
        code.ifeq(ret);

        code.aload(0);
        code.getfield(CD_SCREEN, "odybabcrevyrvbud", CD_DOC);
        code.astore(docSlot);
        code.aload(docSlot);
        code.ifnull(ret);

        code.fconst_0();
        code.fconst_0();
        code.aload(0);
        code.getfield(CD_SCREEN, "width", CD_int);
        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
        code.invokestatic(CD_CAMERA, "odybabcrevyrvbud",
                MethodTypeDesc.of(CD_SCREEN_PROJ, CD_float, CD_float, CD_int, CD_int));
        code.astore(tlSlot);
        code.aload(tlSlot);
        code.ifnull(ret);

        code.ldc(32.0f);
        code.ldc(32.0f);
        code.aload(0);
        code.getfield(CD_SCREEN, "width", CD_int);
        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
        code.invokestatic(CD_CAMERA, "odybabcrevyrvbud",
                MethodTypeDesc.of(CD_SCREEN_PROJ, CD_float, CD_float, CD_int, CD_int));
        code.astore(brSlot);
        code.aload(brSlot);
        code.ifnull(ret);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(x0Slot);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(x1Slot);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(y0Slot);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(y1Slot);

        code.aload(docSlot);
        code.invokevirtual(CD_DOC, "width", MethodTypeDesc.of(CD_int));
        code.istore(wSlot);
        code.aload(docSlot);
        code.invokevirtual(CD_DOC, "height", MethodTypeDesc.of(CD_int));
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
        code.getfield(CD_SCREEN, "width", CD_int);
        code.dload(x1Slot);
        code.invokestatic(CD_MATH, "ceil", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(cx1Slot);

        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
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
        code.dload(x1Slot);
        code.dload(x0Slot);
        code.dsub();
        code.iload(iSlot);
        code.i2d();
        code.dmul();
        code.iload(wSlot);
        code.i2d();
        code.ddiv();
        code.dadd();
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.istore(posSlot);

        code.iload(posSlot);
        code.iflt(vNext);
        code.iload(posSlot);
        code.aload(0);
        code.getfield(CD_SCREEN, "width", CD_int);
        code.if_icmpge(vNext);

        Label vMajor = code.newLabel();
        Label vColorDone = code.newLabel();
        code.iload(iSlot);
        code.bipush(8);
        code.irem();
        code.ifeq(vMajor);
        code.ldc(0x2CFFFFFF);
        code.goto_(vColorDone);
        code.labelBinding(vMajor);
        code.ldc(0x55FFFFFF);
        code.labelBinding(vColorDone);
        code.istore(colorSlot);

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
        code.dload(y1Slot);
        code.dload(y0Slot);
        code.dsub();
        code.iload(iSlot);
        code.i2d();
        code.dmul();
        code.iload(hSlot);
        code.i2d();
        code.ddiv();
        code.dadd();
        code.invokestatic(CD_MATH, "round", MethodTypeDesc.of(CD_long, CD_double));
        code.l2i();
        code.istore(posSlot);

        code.iload(posSlot);
        code.iflt(hNext);
        code.iload(posSlot);
        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
        code.if_icmpge(hNext);

        Label hMajor = code.newLabel();
        Label hColorDone = code.newLabel();
        code.iload(iSlot);
        code.bipush(8);
        code.irem();
        code.ifeq(hMajor);
        code.ldc(0x2CFFFFFF);
        code.goto_(hColorDone);
        code.labelBinding(hMajor);
        code.ldc(0x55FFFFFF);
        code.labelBinding(hColorDone);
        code.istore(colorSlot);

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

    private static void emitDrawOverlay(CodeBuilder code) {
        int tlSlot = code.allocateLocal(TypeKind.REFERENCE);
        int brSlot = code.allocateLocal(TypeKind.REFERENCE);
        int x0Slot = code.allocateLocal(TypeKind.DOUBLE);
        int x1Slot = code.allocateLocal(TypeKind.DOUBLE);
        int y0Slot = code.allocateLocal(TypeKind.DOUBLE);
        int y1Slot = code.allocateLocal(TypeKind.DOUBLE);
        int owSlot = code.allocateLocal(TypeKind.INT);
        int ohSlot = code.allocateLocal(TypeKind.INT);
        int ySlot = code.allocateLocal(TypeKind.INT);
        int xSlot = code.allocateLocal(TypeKind.INT);
        int py0Slot = code.allocateLocal(TypeKind.INT);
        int py1Slot = code.allocateLocal(TypeKind.INT);
        int px0Slot = code.allocateLocal(TypeKind.INT);
        int px1Slot = code.allocateLocal(TypeKind.INT);
        int colSlot = code.allocateLocal(TypeKind.INT);

        Label ret = code.newLabel();
        code.invokestatic(CD_HOOK, "hasActiveOverlay", MethodTypeDesc.of(CD_boolean));
        code.ifeq(ret);

        code.fconst_0();
        code.fconst_0();
        code.aload(0);
        code.getfield(CD_SCREEN, "width", CD_int);
        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
        code.invokestatic(CD_CAMERA, "odybabcrevyrvbud",
                MethodTypeDesc.of(CD_SCREEN_PROJ, CD_float, CD_float, CD_int, CD_int));
        code.astore(tlSlot);
        code.aload(tlSlot);
        code.ifnull(ret);

        code.ldc(32.0f);
        code.ldc(32.0f);
        code.aload(0);
        code.getfield(CD_SCREEN, "width", CD_int);
        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
        code.invokestatic(CD_CAMERA, "odybabcrevyrvbud",
                MethodTypeDesc.of(CD_SCREEN_PROJ, CD_float, CD_float, CD_int, CD_int));
        code.astore(brSlot);
        code.aload(brSlot);
        code.ifnull(ret);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(x0Slot);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "x", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(x1Slot);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(y0Slot);

        code.aload(tlSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.aload(brSlot);
        code.invokevirtual(CD_SCREEN_PROJ, "y", MethodTypeDesc.of(CD_double));
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_double, CD_double, CD_double));
        code.dstore(y1Slot);

        code.invokestatic(CD_HOOK, "getOverlayWidth", MethodTypeDesc.of(CD_int));
        code.istore(owSlot);
        code.invokestatic(CD_HOOK, "getOverlayHeight", MethodTypeDesc.of(CD_int));
        code.istore(ohSlot);
        code.iload(owSlot);
        code.ifle(ret);
        code.iload(ohSlot);
        code.ifle(ret);

        code.iconst_0();
        code.istore(ySlot);
        Label yLoop = code.newLabel();
        Label yEnd = code.newLabel();
        Label yNext = code.newLabel();
        code.labelBinding(yLoop);
        code.iload(ySlot);
        code.iload(ohSlot);
        code.if_icmpge(yEnd);

        // py0 = floor(y0 + (y1 - y0) * y / oh)
        code.dload(y0Slot);
        code.dload(y1Slot);
        code.dload(y0Slot);
        code.dsub();
        code.iload(ySlot);
        code.i2d();
        code.dmul();
        code.iload(ohSlot);
        code.i2d();
        code.ddiv();
        code.dadd();
        code.invokestatic(CD_MATH, "floor", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.istore(py0Slot);

        // py1 = ceil(y0 + (y1 - y0) * (y + 1) / oh)
        code.dload(y0Slot);
        code.dload(y1Slot);
        code.dload(y0Slot);
        code.dsub();
        code.iload(ySlot);
        code.iconst_1();
        code.iadd();
        code.i2d();
        code.dmul();
        code.iload(ohSlot);
        code.i2d();
        code.ddiv();
        code.dadd();
        code.invokestatic(CD_MATH, "ceil", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.istore(py1Slot);

        code.iload(py1Slot);
        code.ifle(yNext);
        code.iload(py0Slot);
        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
        code.if_icmpge(yNext);

        code.iconst_0();
        code.iload(py0Slot);
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(py0Slot);

        code.aload(0);
        code.getfield(CD_SCREEN, "height", CD_int);
        code.iload(py1Slot);
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(py1Slot);

        code.iload(py1Slot);
        code.iload(py0Slot);
        code.if_icmple(yNext);

        code.iconst_0();
        code.istore(xSlot);
        Label xLoop = code.newLabel();
        Label xEnd = code.newLabel();
        Label xNext = code.newLabel();
        code.labelBinding(xLoop);
        code.iload(xSlot);
        code.iload(owSlot);
        code.if_icmpge(xEnd);

        // px0 = floor(x0 + (x1 - x0) * x / ow)
        code.dload(x0Slot);
        code.dload(x1Slot);
        code.dload(x0Slot);
        code.dsub();
        code.iload(xSlot);
        code.i2d();
        code.dmul();
        code.iload(owSlot);
        code.i2d();
        code.ddiv();
        code.dadd();
        code.invokestatic(CD_MATH, "floor", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.istore(px0Slot);

        // px1 = ceil(x0 + (x1 - x0) * (x + 1) / ow)
        code.dload(x0Slot);
        code.dload(x1Slot);
        code.dload(x0Slot);
        code.dsub();
        code.iload(xSlot);
        code.iconst_1();
        code.iadd();
        code.i2d();
        code.dmul();
        code.iload(owSlot);
        code.i2d();
        code.ddiv();
        code.dadd();
        code.invokestatic(CD_MATH, "ceil", MethodTypeDesc.of(CD_double, CD_double));
        code.d2i();
        code.istore(px1Slot);

        code.iload(px1Slot);
        code.ifle(xNext);
        code.iload(px0Slot);
        code.aload(0);
        code.getfield(CD_SCREEN, "width", CD_int);
        code.if_icmpge(xNext);

        code.iconst_0();
        code.iload(px0Slot);
        code.invokestatic(CD_MATH, "max", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(px0Slot);

        code.aload(0);
        code.getfield(CD_SCREEN, "width", CD_int);
        code.iload(px1Slot);
        code.invokestatic(CD_MATH, "min", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(px1Slot);

        code.iload(px1Slot);
        code.iload(px0Slot);
        code.if_icmple(xNext);

        code.iload(xSlot);
        code.iload(ySlot);
        code.invokestatic(CD_HOOK, "getOverlayColor", MethodTypeDesc.of(CD_int, CD_int, CD_int));
        code.istore(colSlot);
        code.iload(colSlot);
        code.ifeq(xNext);

        code.aload(1);
        code.iload(px0Slot);
        code.iload(py0Slot);
        code.iload(px1Slot);
        code.iload(py1Slot);
        code.iload(colSlot);
        code.invokevirtual(CD_GUI, "fill", MethodTypeDesc.of(CD_void, CD_int, CD_int, CD_int, CD_int, CD_int));

        code.labelBinding(xNext);
        code.iinc(xSlot, 1);
        code.goto_(xLoop);
        code.labelBinding(xEnd);

        code.labelBinding(yNext);
        code.iinc(ySlot, 1);
        code.goto_(yLoop);
        code.labelBinding(yEnd);

        code.labelBinding(ret);
    }
}
