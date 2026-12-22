package paintzoom;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.ClassDesc;
import java.lang.instrument.Instrumentation;
import java.lang.module.ModuleReader;
import java.lang.module.ResolvedModule;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Automatically resolves obfuscated SAO painting classes, fields, and methods
 * from invariant bytecode structures across mod versions (0.4.6, 0.4.7, and future updates).
 */
public final class PaintZoomMapper {

    private static final String SAO_PKG_PREFIX = "com/cxrpss/saomod/";
    private static final String FOV_DESC = "(Lnet/neoforged/neoforge/client/event/ViewportEvent$ComputeFov;)V";
    private static final String DRAW_BTN_DESC =
            "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIILjava/lang/String;ZLjava/lang/Runnable;DDZ)V";

    private PaintZoomMapper() {}

    public static final class Mappings {
        public final String cameraInternal;
        public final String screenInternal;
        public final String easelRendererInternal;
        public final String easelBlockInternal;

        public final ClassDesc cdCamera;
        public final ClassDesc cdCanvasPos;
        public final ClassDesc cdScreenProj;
        public final ClassDesc cdFrameSize;
        public final ClassDesc cdScreen;
        public final ClassDesc cdTextbox;
        public final ClassDesc cdDoc;
        public final ClassDesc cdEaselRenderer;
        public final ClassDesc cdEaselBlock;

        public final String camFovField;
        public final String camEnterMethod;
        public final String camExitMethod;
        public final String camIsActiveMethod;
        public final String camZoomStepMethod;
        public final String camUnprojectMethod;
        public final String camProjectMethod;
        public final String camComputePoseMethod;
        public final String camComputePoseDesc;
        public final String camUnprojectDesc;
        public final String camGetFrameSizeMethod;

        public final String frameWidthMethod;
        public final String frameHeightMethod;

        public final String textboxField1;
        public final String textboxField2;
        public final String textboxIsFocusedMethod;

        public final String screenDocField;
        public final String screenExportingField;
        public final String screenCompositeField;
        public final String screenSelectedColorField;

        public final String screenIsOverUiMethod;
        public final String screenUpdateHoverMethod;
        public final String screenCellAtMethod;
        public final String screenDrawButtonMethod;

        public final String docWidthMethod;
        public final String docHeightMethod;
        public final String docColorsMethod;

        public Mappings(
                String cameraInternal,
                String screenInternal,
                String easelRendererInternal,
                String easelBlockInternal,
                ClassDesc cdCamera,
                ClassDesc cdCanvasPos,
                ClassDesc cdScreenProj,
                ClassDesc cdFrameSize,
                ClassDesc cdScreen,
                ClassDesc cdTextbox,
                ClassDesc cdDoc,
                ClassDesc cdEaselRenderer,
                ClassDesc cdEaselBlock,
                String camFovField,
                String camEnterMethod,
                String camExitMethod,
                String camIsActiveMethod,
                String camZoomStepMethod,
                String camUnprojectMethod,
                String camProjectMethod,
                String camComputePoseMethod,
                String camComputePoseDesc,
                String camUnprojectDesc,
                String camGetFrameSizeMethod,
                String frameWidthMethod,
                String frameHeightMethod,
                String textboxField1,
                String textboxField2,
                String textboxIsFocusedMethod,
                String screenDocField,
                String screenExportingField,
                String screenCompositeField,
                String screenSelectedColorField,
                String screenIsOverUiMethod,
                String screenUpdateHoverMethod,
                String screenCellAtMethod,
                String screenDrawButtonMethod,
                String docWidthMethod,
                String docHeightMethod,
                String docColorsMethod) {
            this.cameraInternal = cameraInternal;
            this.screenInternal = screenInternal;
            this.easelRendererInternal = easelRendererInternal;
            this.easelBlockInternal = easelBlockInternal;
            this.cdCamera = cdCamera;
            this.cdCanvasPos = cdCanvasPos;
            this.cdScreenProj = cdScreenProj;
            this.cdFrameSize = cdFrameSize;
            this.cdScreen = cdScreen;
            this.cdTextbox = cdTextbox;
            this.cdDoc = cdDoc;
            this.cdEaselRenderer = cdEaselRenderer;
            this.cdEaselBlock = cdEaselBlock;
            this.camFovField = camFovField;
            this.camEnterMethod = camEnterMethod;
            this.camExitMethod = camExitMethod;
            this.camIsActiveMethod = camIsActiveMethod;
            this.camZoomStepMethod = camZoomStepMethod;
            this.camUnprojectMethod = camUnprojectMethod;
            this.camProjectMethod = camProjectMethod;
            this.camComputePoseMethod = camComputePoseMethod;
            this.camComputePoseDesc = camComputePoseDesc;
            this.camUnprojectDesc = camUnprojectDesc;
            this.camGetFrameSizeMethod = camGetFrameSizeMethod;
            this.frameWidthMethod = frameWidthMethod;
            this.frameHeightMethod = frameHeightMethod;
            this.textboxField1 = textboxField1;
            this.textboxField2 = textboxField2;
            this.textboxIsFocusedMethod = textboxIsFocusedMethod;
            this.screenDocField = screenDocField;
            this.screenExportingField = screenExportingField;
            this.screenCompositeField = screenCompositeField;
            this.screenSelectedColorField = screenSelectedColorField;
            this.screenIsOverUiMethod = screenIsOverUiMethod;
            this.screenUpdateHoverMethod = screenUpdateHoverMethod;
            this.screenCellAtMethod = screenCellAtMethod;
            this.screenDrawButtonMethod = screenDrawButtonMethod;
            this.docWidthMethod = docWidthMethod;
            this.docHeightMethod = docHeightMethod;
            this.docColorsMethod = docColorsMethod;
        }

        public String toSummaryString() {
            return "camera=" + cameraInternal
                    + " screen=" + screenInternal
                    + " easelRenderer=" + easelRendererInternal
                    + " easelBlock=" + easelBlockInternal
                    + " frameSize=" + cdFrameSize.displayName()
                    + " doc=" + cdDoc.displayName()
                    + " textbox=" + cdTextbox.displayName()
                    + " fovField=" + camFovField
                    + " cellAt=" + screenCellAtMethod
                    + " selectedColor=" + screenSelectedColorField;
        }
    }

    public static Mappings resolveFromInstrumentation(Instrumentation inst) throws Exception {
        Class<?> saoAnchor = null;
        for (Class<?> cls : inst.getAllLoadedClasses()) {
            String n = cls.getName();
            if ("com.cxrpss.saomod.SaoMod".equals(n) || "com.cxrpss.saomod.SaoModClient".equals(n)) {
                saoAnchor = cls;
                break;
            }
            if (saoAnchor == null && n.startsWith("com.cxrpss.saomod.")) {
                saoAnchor = cls;
            }
        }
        if (saoAnchor == null) {
            throw new IllegalStateException("Sword Art Offline mod classes are not loaded in target JVM");
        }

        // Strategy 1: Java 9+ ModuleLayer / ModuleReader (handles NeoForge union:// jars directly)
        Module mod = saoAnchor.getModule();
        if (mod != null && mod.isNamed() && mod.getLayer() != null) {
            Optional<ResolvedModule> resolved = mod.getLayer().configuration().findModule(mod.getName());
            if (resolved.isPresent()) {
                try (ModuleReader reader = resolved.get().reference().open()) {
                    List<String> candidates = reader.list()
                            .filter(res -> res.startsWith(SAO_PKG_PREFIX) && res.endsWith(".class"))
                            .toList();
                    if (!candidates.isEmpty()) {
                        return resolveFromResources(candidates, res -> readFromModule(reader, res));
                    }
                }
            }
        }

        // Strategy 2: CodeSource ZipFile on disk (supports file:, jar:, and NeoForge union: URLs)
        if (saoAnchor.getProtectionDomain() != null && saoAnchor.getProtectionDomain().getCodeSource() != null) {
            URL loc = saoAnchor.getProtectionDomain().getCodeSource().getLocation();
            File f = extractJarFileFromUrl(loc);
            if (f != null && f.isFile()) {
                try (ZipFile zf = new ZipFile(f)) {
                    return resolveFromZip(zf);
                }
            }
        }

        // Strategy 3: ClassLoader resource fallback for loaded classes
        ClassLoader cl = saoAnchor.getClassLoader();
        List<String> loadedResources = new ArrayList<>();
        for (Class<?> cls : inst.getAllLoadedClasses()) {
            if (cls.getName().startsWith("com.cxrpss.saomod.")) {
                loadedResources.add(cls.getName().replace('.', '/') + ".class");
            }
        }
        return resolveFromResources(loadedResources, res -> readFromLoader(cl, res));
    }

    public static Mappings resolveFromZip(ZipFile zf) throws Exception {
        List<String> entries = new ArrayList<>();
        Enumeration<? extends ZipEntry> en = zf.entries();
        while (en.hasMoreElements()) {
            ZipEntry ze = en.nextElement();
            String name = ze.getName();
            if (name.startsWith(SAO_PKG_PREFIX) && name.endsWith(".class")) {
                entries.add(name);
            }
        }
        return resolveFromResources(entries, name -> readFromZip(zf, name));
    }

    private static Mappings resolveFromResources(
            List<String> classResources,
            Function<String, byte[]> reader) throws Exception {
        ClassFile cf = ClassFile.of();
        ClassModel camModel = null;

        for (String res : classResources) {
            byte[] bytes = reader.apply(res);
            if (bytes == null) {
                continue;
            }
            ClassModel cm = cf.parse(bytes);
            if (isCameraController(cm)) {
                camModel = cm;
                break;
            }
        }
        if (camModel == null) {
            throw new IllegalStateException("Could not locate SAO painting camera controller class");
        }

        return resolveFromCameraModel(cf, camModel, classResources, reader);
    }

    private static boolean isCameraController(ClassModel cm) {
        boolean hasFov = false;
        boolean hasProj = false;
        for (MethodModel mm : cm.methods()) {
            String desc = mm.methodTypeSymbol().descriptorString();
            if (FOV_DESC.equals(desc)) {
                hasFov = true;
            }
            if (mm.code().isPresent()) {
                for (CodeElement ce : mm.code().get()) {
                    if (ce instanceof InvokeInstruction inv
                            && "projectPointToScreen".equals(inv.name().stringValue())) {
                        hasProj = true;
                    }
                }
            }
        }
        return hasFov && hasProj;
    }

    private static Mappings resolveFromCameraModel(
            ClassFile cf,
            ClassModel camModel,
            List<String> classResources,
            Function<String, byte[]> reader) throws Exception {
        String cameraInternal = camModel.thisClass().asInternalName();
        ClassDesc cdCamera = ClassDesc.ofInternalName(cameraInternal);

        String camEnterMethod = null;
        String camFovField = null;
        String camExitMethod = null;
        String camIsActiveMethod = null;
        String camZoomStepMethod = null;
        String camComputePoseMethod = null;
        String camComputePoseDesc = null;
        String camUnprojectMethod = null;
        String camUnprojectDesc = null;
        ClassDesc cdCanvasPos = null;
        String camProjectMethod = null;
        ClassDesc cdScreenProj = null;

        String camGetFrameSizeMethod = null;
        ClassDesc cdFrameSize = null;
        String frameWidthMethod = null;
        String frameHeightMethod = null;
        String screenInternal = null;

        String innerPrefix = "L" + cameraInternal + "$";

        for (MethodModel mm : camModel.methods()) {
            String mName = mm.methodName().stringValue();
            String desc = mm.methodTypeSymbol().descriptorString();

            if ("(Lnet/minecraft/core/BlockPos;)V".equals(desc)) {
                camEnterMethod = mName;
                if (mm.code().isPresent()) {
                    boolean saw32 = false;
                    for (CodeElement ce : mm.code().get()) {
                        if (ce instanceof ConstantInstruction ci && ci.constantValue() instanceof Float f && f == 32.0f) {
                            saw32 = true;
                        } else if (saw32 && ce instanceof FieldInstruction fi
                                && fi.opcode() == Opcode.PUTSTATIC
                                && fi.owner().asInternalName().equals(cameraInternal)
                                && "F".equals(fi.typeSymbol().descriptorString())) {
                            camFovField = fi.name().stringValue();
                            saw32 = false;
                        }
                    }
                }
            } else if ("()V".equals(desc) && !"<clinit>".equals(mName) && mm.code().isPresent()) {
                for (CodeElement ce : mm.code().get()) {
                    if (ce instanceof InvokeInstruction inv
                            && "net/minecraft/client/Options".equals(inv.owner().asInternalName())
                            && "setCameraType".equals(inv.name().stringValue())) {
                        camExitMethod = mName;
                        break;
                    }
                }
            } else if ("()Z".equals(desc)
                    && (mm.flags().flagsMask() & ClassFile.ACC_PUBLIC) != 0
                    && (mm.flags().flagsMask() & ClassFile.ACC_STATIC) != 0
                    && !mName.startsWith("lambda$")) {
                camIsActiveMethod = mName;
            } else if ("(I)V".equals(desc)
                    && (mm.flags().flagsMask() & ClassFile.ACC_PUBLIC) != 0
                    && (mm.flags().flagsMask() & ClassFile.ACC_STATIC) != 0
                    && !mName.startsWith("lambda$")) {
                camZoomStepMethod = mName;
            } else if (desc.startsWith("(F)" + innerPrefix)) {
                camComputePoseMethod = mName;
                camComputePoseDesc = desc;
            } else if (desc.startsWith("(DDII)" + innerPrefix)) {
                camUnprojectMethod = mName;
                camUnprojectDesc = desc;
                cdCanvasPos = mm.methodTypeSymbol().returnType();
            } else if (desc.startsWith("(FFII)" + innerPrefix)) {
                camProjectMethod = mName;
                cdScreenProj = mm.methodTypeSymbol().returnType();
            } else if ("(FF)Lnet/minecraft/world/phys/Vec3;".equals(desc) && mm.code().isPresent()) {
                boolean saw8 = false;
                boolean saw20 = false;
                for (CodeElement ce : mm.code().get()) {
                    if (ce instanceof InvokeInstruction inv
                            && inv.opcode() == Opcode.INVOKESTATIC
                            && inv.owner().asInternalName().equals(cameraInternal)
                            && inv.typeSymbol().parameterCount() == 0) {
                        camGetFrameSizeMethod = inv.name().stringValue();
                        cdFrameSize = inv.typeSymbol().returnType();
                    } else if (ce instanceof ConstantInstruction ci && ci.constantValue() instanceof Double d) {
                        if (d == 8.0d) {
                            saw8 = true;
                            saw20 = false;
                        } else if (d == 20.0d) {
                            saw20 = true;
                            saw8 = false;
                        }
                    } else if (cdFrameSize != null && ce instanceof InvokeInstruction inv
                            && inv.opcode() == Opcode.INVOKEVIRTUAL
                            && inv.owner().asSymbol().equals(cdFrameSize)
                            && "()F".equals(inv.typeSymbol().descriptorString())) {
                        if (saw8 && frameWidthMethod == null) {
                            frameWidthMethod = inv.name().stringValue();
                            saw8 = false;
                        } else if (saw20 && frameHeightMethod == null) {
                            frameHeightMethod = inv.name().stringValue();
                            saw20 = false;
                        }
                    }
                }
            }
        }

        if (camGetFrameSizeMethod != null && cdFrameSize != null) {
            for (MethodModel mm : camModel.methods()) {
                if (camGetFrameSizeMethod.equals(mm.methodName().stringValue())
                        && mm.methodTypeSymbol().parameterCount() == 0
                        && cdFrameSize.equals(mm.methodTypeSymbol().returnType())
                        && mm.code().isPresent()) {
                    for (CodeElement ce : mm.code().get()) {
                        if (ce instanceof TypeCheckInstruction tci && tci.opcode() == Opcode.INSTANCEOF) {
                            String internal = tci.type().asInternalName();
                            if (internal.startsWith(SAO_PKG_PREFIX)) {
                                screenInternal = internal;
                                break;
                            }
                        }
                    }
                }
            }
        }

        requireNonNull(camEnterMethod, "camEnterMethod");
        requireNonNull(camFovField, "camFovField");
        requireNonNull(camExitMethod, "camExitMethod");
        requireNonNull(camIsActiveMethod, "camIsActiveMethod");
        requireNonNull(camZoomStepMethod, "camZoomStepMethod");
        requireNonNull(camComputePoseMethod, "camComputePoseMethod");
        requireNonNull(camUnprojectMethod, "camUnprojectMethod");
        requireNonNull(camProjectMethod, "camProjectMethod");
        requireNonNull(camGetFrameSizeMethod, "camGetFrameSizeMethod");
        requireNonNull(cdFrameSize, "cdFrameSize");
        requireNonNull(frameWidthMethod, "frameWidthMethod");
        requireNonNull(frameHeightMethod, "frameHeightMethod");
        requireNonNull(screenInternal, "screenInternal");

        byte[] scrBytes = reader.apply(screenInternal + ".class");
        if (scrBytes == null) {
            throw new IllegalStateException("Could not load bytecode for screen class: " + screenInternal);
        }
        ClassModel scrModel = cf.parse(scrBytes);
        ClassDesc cdScreen = ClassDesc.ofInternalName(screenInternal);

        String screenIsOverUiMethod = null;
        String screenUpdateHoverMethod = null;
        String screenCellAtMethod = null;
        String screenDrawButtonMethod = null;

        ClassDesc cdTextbox = null;
        String textboxField1 = null;
        String textboxField2 = null;
        String textboxIsFocusedMethod = null;

        for (MethodModel mm : scrModel.methods()) {
            String mName = mm.methodName().stringValue();
            String desc = mm.methodTypeSymbol().descriptorString();
            if ("(DD)Z".equals(desc) && !mName.startsWith("lambda$")) {
                screenIsOverUiMethod = mName;
            } else if ("(DD)V".equals(desc) && !mName.startsWith("lambda$")) {
                if (!"mouseMoved".equals(mName) || screenUpdateHoverMethod == null) {
                    screenUpdateHoverMethod = mName;
                }
            } else if ("(DD)[I".equals(desc) && !mName.startsWith("lambda$")) {
                screenCellAtMethod = mName;
            } else if (DRAW_BTN_DESC.equals(desc)) {
                screenDrawButtonMethod = mName;
            } else if ("mouseScrolled".equals(mName) && "(DDDD)Z".equals(desc) && mm.code().isPresent()) {
                String lastTbField = null;
                ClassDesc lastTbType = null;
                for (CodeElement ce : mm.code().get()) {
                    if (ce instanceof FieldInstruction fi
                            && fi.opcode() == Opcode.GETFIELD
                            && fi.owner().asInternalName().equals(screenInternal)
                            && fi.typeSymbol().descriptorString().startsWith("L" + SAO_PKG_PREFIX)) {
                        lastTbField = fi.name().stringValue();
                        lastTbType = fi.typeSymbol();
                    } else if (lastTbField != null && ce instanceof InvokeInstruction inv
                            && inv.opcode() == Opcode.INVOKEVIRTUAL
                            && inv.owner().asSymbol().equals(lastTbType)
                            && "()Z".equals(inv.typeSymbol().descriptorString())) {
                        if (textboxField1 == null) {
                            textboxField1 = lastTbField;
                            cdTextbox = lastTbType;
                            textboxIsFocusedMethod = inv.name().stringValue();
                        } else if (textboxField2 == null && !lastTbField.equals(textboxField1)) {
                            textboxField2 = lastTbField;
                        }
                        lastTbField = null;
                    }
                }
            }
        }

        requireNonNull(screenIsOverUiMethod, "screenIsOverUiMethod");
        requireNonNull(screenUpdateHoverMethod, "screenUpdateHoverMethod");
        requireNonNull(screenCellAtMethod, "screenCellAtMethod");
        requireNonNull(screenDrawButtonMethod, "screenDrawButtonMethod");
        requireNonNull(cdTextbox, "cdTextbox");
        requireNonNull(textboxField1, "textboxField1");
        requireNonNull(textboxField2, "textboxField2");
        requireNonNull(textboxIsFocusedMethod, "textboxIsFocusedMethod");

        ClassDesc cdDoc = null;
        String screenDocField = null;
        String screenExportingField = null;
        String screenCompositeField = null;
        String screenSelectedColorField = null;

        for (MethodModel mm : scrModel.methods()) {
            if ("mouseClicked".equals(mm.methodName().stringValue())
                    && "(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z".equals(mm.methodTypeSymbol().descriptorString())
                    && mm.code().isPresent()) {
                boolean afterCellAt = false;
                for (CodeElement ce : mm.code().get()) {
                    if (!afterCellAt) {
                        if (ce instanceof InvokeInstruction inv
                                && inv.opcode() == Opcode.INVOKEVIRTUAL
                                && inv.owner().asInternalName().equals(screenInternal)
                                && inv.name().stringValue().equals(screenCellAtMethod)
                                && "(DD)[I".equals(inv.typeSymbol().descriptorString())) {
                            afterCellAt = true;
                        }
                        continue;
                    }
                    if (ce instanceof FieldInstruction fi && fi.owner().asInternalName().equals(screenInternal)) {
                        String fd = fi.typeSymbol().descriptorString();
                        if (fi.opcode() == Opcode.GETFIELD) {
                            if (screenDocField == null && fd.startsWith("L" + SAO_PKG_PREFIX)) {
                                screenDocField = fi.name().stringValue();
                                cdDoc = fi.typeSymbol();
                            } else if (screenExportingField == null && "Z".equals(fd)) {
                                screenExportingField = fi.name().stringValue();
                            } else if (screenCompositeField == null && "[I".equals(fd)) {
                                screenCompositeField = fi.name().stringValue();
                            }
                        } else if (fi.opcode() == Opcode.PUTFIELD && screenSelectedColorField == null && "I".equals(fd)) {
                            screenSelectedColorField = fi.name().stringValue();
                        }
                    }
                }
            }
        }

        requireNonNull(cdDoc, "cdDoc");
        requireNonNull(screenDocField, "screenDocField");
        requireNonNull(screenExportingField, "screenExportingField");
        requireNonNull(screenCompositeField, "screenCompositeField");
        requireNonNull(screenSelectedColorField, "screenSelectedColorField");

        String docDesc = cdDoc.descriptorString();
        String docInternal = docDesc.substring(1, docDesc.length() - 1);
        String[] docMethods = resolveDocMethods(cf, scrModel, screenCellAtMethod, cdDoc, reader.apply(docInternal + ".class"));
        String docWidthMethod = docMethods[0];
        String docHeightMethod = docMethods[1];
        String docColorsMethod = docMethods[2];

        String easelRendererInternal = findEaselRenderer(cf, classResources, reader, docDesc);
        ClassDesc cdEaselRenderer = easelRendererInternal != null ? ClassDesc.ofInternalName(easelRendererInternal) : null;
        String easelBlockInternal = findEaselBlock(cf, classResources, reader, easelRendererInternal);
        ClassDesc cdEaselBlock = easelBlockInternal != null ? ClassDesc.ofInternalName(easelBlockInternal) : null;

        return new Mappings(
                cameraInternal,
                screenInternal,
                easelRendererInternal,
                easelBlockInternal,
                cdCamera,
                cdCanvasPos,
                cdScreenProj,
                cdFrameSize,
                cdScreen,
                cdTextbox,
                cdDoc,
                cdEaselRenderer,
                cdEaselBlock,
                camFovField,
                camEnterMethod,
                camExitMethod,
                camIsActiveMethod,
                camZoomStepMethod,
                camUnprojectMethod,
                camProjectMethod,
                camComputePoseMethod,
                camComputePoseDesc,
                camUnprojectDesc,
                camGetFrameSizeMethod,
                frameWidthMethod,
                frameHeightMethod,
                textboxField1,
                textboxField2,
                textboxIsFocusedMethod,
                screenDocField,
                screenExportingField,
                screenCompositeField,
                screenSelectedColorField,
                screenIsOverUiMethod,
                screenUpdateHoverMethod,
                screenCellAtMethod,
                screenDrawButtonMethod,
                docWidthMethod,
                docHeightMethod,
                docColorsMethod);
    }

    private static String findEaselRenderer(
            ClassFile cf,
            List<String> classResources,
            Function<String, byte[]> reader,
            String docDesc) {
        if (classResources == null || docDesc == null) {
            return null;
        }
        for (String res : classResources) {
            if (res.contains("$")) {
                continue;
            }
            byte[] bytes = reader.apply(res);
            if (bytes == null) {
                continue;
            }
            ClassModel cm = cf.parse(bytes);
            if (isEaselRenderer(cm, docDesc)) {
                return cm.thisClass().asInternalName();
            }
        }
        return null;
    }

    private static String findEaselBlock(
            ClassFile cf,
            List<String> classResources,
            Function<String, byte[]> reader,
            String easelRendererInternal) {
        if (classResources == null || easelRendererInternal == null) {
            return null;
        }
        byte[] berBytes = reader.apply(easelRendererInternal + ".class");
        if (berBytes == null) {
            return null;
        }
        ClassModel berModel = cf.parse(berBytes);
        String easelBeInternal = null;
        for (MethodModel mm : berModel.methods()) {
            String desc = mm.methodTypeSymbol().descriptorString();
            if (desc.startsWith("(L") && desc.endsWith(";)Lnet/minecraft/world/phys/AABB;")) {
                easelBeInternal = desc.substring(2, desc.indexOf(';'));
                break;
            }
        }
        if (easelBeInternal == null) {
            return null;
        }
        String newBeDesc = "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/world/level/block/entity/BlockEntity;";
        for (String res : classResources) {
            if (res.contains("$")) {
                continue;
            }
            byte[] bytes = reader.apply(res);
            if (bytes == null) {
                continue;
            }
            ClassModel cm = cf.parse(bytes);
            for (MethodModel mm : cm.methods()) {
                if ("newBlockEntity".equals(mm.methodName().stringValue())
                        && newBeDesc.equals(mm.methodTypeSymbol().descriptorString())
                        && mm.code().isPresent()) {
                    for (CodeElement ce : mm.code().get()) {
                        if (ce instanceof NewObjectInstruction noi
                                && easelBeInternal.equals(noi.className().asInternalName())) {
                            return cm.thisClass().asInternalName();
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean isEaselRenderer(ClassModel cm, String docDesc) {
        boolean implementsBer = cm.interfaces().stream()
                .anyMatch(i -> "net/minecraft/client/renderer/blockentity/BlockEntityRenderer".equals(i.asInternalName()));
        if (!implementsBer) {
            return false;
        }
        boolean hasStandaloneKeyField = cm.fields().stream()
                .anyMatch(f -> "Lnet/neoforged/neoforge/client/model/standalone/StandaloneModelKey;"
                        .equals(f.fieldTypeSymbol().descriptorString()));
        if (!hasStandaloneKeyField) {
            return false;
        }
        boolean hasSubmitBlockModel = false;
        boolean referencesDoc = false;
        for (MethodModel mm : cm.methods()) {
            if (mm.methodTypeSymbol().descriptorString().contains(docDesc)) {
                referencesDoc = true;
            }
            if (mm.code().isPresent()) {
                for (CodeElement ce : mm.code().get()) {
                    if (ce instanceof InvokeInstruction inv
                            && "net/minecraft/client/renderer/SubmitNodeCollector".equals(inv.owner().asInternalName())
                            && "submitBlockModel".equals(inv.name().stringValue())) {
                        hasSubmitBlockModel = true;
                    } else if (ce instanceof FieldInstruction fi
                            && fi.typeSymbol().descriptorString().equals(docDesc)) {
                        referencesDoc = true;
                    }
                }
            }
        }
        return hasSubmitBlockModel && referencesDoc;
    }

    private static String[] resolveDocMethods(
            ClassFile cf,
            ClassModel scrModel,
            String screenCellAtMethod,
            ClassDesc cdDoc,
            byte[] docBytes) {
        String wMethod = null;
        String hMethod = null;
        String colorsMethod = null;

        // 1. Extract width() and height() from screenCellAtMethod(double, double) -> [I
        for (MethodModel mm : scrModel.methods()) {
            if (screenCellAtMethod.equals(mm.methodName().stringValue())
                    && "(DD)[I".equals(mm.methodTypeSymbol().descriptorString())
                    && mm.code().isPresent()) {
                for (CodeElement ce : mm.code().get()) {
                    if (ce instanceof InvokeInstruction inv
                            && inv.opcode() == Opcode.INVOKEVIRTUAL
                            && inv.owner().asSymbol().equals(cdDoc)
                            && "()I".equals(inv.typeSymbol().descriptorString())) {
                        if (wMethod == null) {
                            wMethod = inv.name().stringValue();
                        } else if (hMethod == null && !inv.name().stringValue().equals(wMethod)) {
                            hMethod = inv.name().stringValue();
                        }
                    }
                }
            }
        }

        // 2. Inspect Doc class for colors()[I (prefer "colors", else find ()[I method containing canvas paper constant -989230)
        if (docBytes != null) {
            ClassModel docModel = cf.parse(docBytes);
            for (MethodModel mm : docModel.methods()) {
                String mName = mm.methodName().stringValue();
                String desc = mm.methodTypeSymbol().descriptorString();
                if ((mm.flags().flagsMask() & ClassFile.ACC_STATIC) != 0) {
                    continue;
                }
                if ("width".equals(mName) && "()I".equals(desc) && wMethod == null) {
                    wMethod = "width";
                } else if ("height".equals(mName) && "()I".equals(desc) && hMethod == null) {
                    hMethod = "height";
                } else if ("colors".equals(mName) && "()[I".equals(desc)) {
                    colorsMethod = "colors";
                } else if ("()[I".equals(desc) && colorsMethod == null && mm.code().isPresent()) {
                    for (CodeElement ce : mm.code().get()) {
                        if (ce instanceof ConstantInstruction ci
                                && ci.constantValue() instanceof Integer iv
                                && iv == -989230) {
                            colorsMethod = mName;
                            break;
                        }
                    }
                }
            }
        }

        if (wMethod == null) wMethod = "width";
        if (hMethod == null) hMethod = "height";
        if (colorsMethod == null) colorsMethod = "colors";
        return new String[] { wMethod, hMethod, colorsMethod };
    }

    private static File extractJarFileFromUrl(URL loc) {
        if (loc == null) {
            return null;
        }
        try {
            if ("file".equalsIgnoreCase(loc.getProtocol())) {
                return new File(loc.toURI());
            }
            String raw = URLDecoder.decode(loc.toString(), StandardCharsets.UTF_8);
            while (raw.startsWith("union:") || raw.startsWith("jar:") || raw.startsWith("file:")) {
                if (raw.startsWith("union:")) raw = raw.substring(6);
                else if (raw.startsWith("jar:")) raw = raw.substring(4);
                else if (raw.startsWith("file:")) raw = raw.substring(5);
            }
            int bang = raw.indexOf('!');
            if (bang >= 0) {
                raw = raw.substring(0, bang);
            }
            int hash = raw.lastIndexOf('#');
            if (hash > 0 && !raw.substring(hash).contains("/") && !raw.substring(hash).contains("\\")) {
                raw = raw.substring(0, hash);
            }
            while (raw.startsWith("/") && raw.length() > 2 && raw.charAt(2) == ':') {
                raw = raw.substring(1);
            }
            File f = new File(raw);
            return f.isFile() ? f : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void requireNonNull(Object val, String label) {
        if (val == null) {
            throw new IllegalStateException("Auto-mapper failed to resolve symbol: " + label);
        }
    }

    private static byte[] readFromModule(ModuleReader reader, String resourcePath) {
        try {
            Optional<InputStream> opt = reader.open(resourcePath);
            if (opt.isEmpty()) {
                return null;
            }
            try (InputStream is = opt.get()) {
                return is.readAllBytes();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static byte[] readFromZip(ZipFile zf, String resourcePath) {
        try {
            ZipEntry ze = zf.getEntry(resourcePath);
            if (ze == null) {
                return null;
            }
            try (InputStream is = zf.getInputStream(ze)) {
                return is.readAllBytes();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static byte[] readFromLoader(ClassLoader cl, String resourcePath) {
        if (cl == null) {
            return null;
        }
        try (InputStream is = cl.getResourceAsStream(resourcePath)) {
            return is != null ? is.readAllBytes() : null;
        } catch (IOException e) {
            return null;
        }
    }
}
