package com.sirdank.gethooked.patch;

import com.sirdank.gethooked.resolve.Symbols;
import com.sirdank.gethooked.resolve.Symbols.Symbol;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.Label;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Puts calls to {@code Hooks.fire} into game methods as their classes load. Hooks are added one at a time and the class is
 * verified after each: one that does not verify is left out and reported, the others and the class itself stay.
 */
public final class Patcher {

    /** Where in the method. ENTER sees the arguments and may answer for the method; EXIT runs before every return. */
    public enum At { ENTER, EXIT }

    /**
     * {@code cancel}: ENTER may answer for the method. {@code args}: ENTER may change the arguments.
     * {@code result}: EXIT sees what the method returns and may answer with something else.
     */
    public record Hook(String id, Symbol target, At at, boolean cancel, boolean args, boolean result) {
        public Hook(String id, Symbol target, At at, boolean cancel) { this(id, target, at, cancel, false, false); }
    }

    private static final ClassDesc HOOKS = ClassDesc.of("com.sirdank.gethooked.runtime.Hooks");
    private static final ClassDesc OBJECTS = ConstantDescs.CD_Object.arrayType();
    private static final MethodTypeDesc FIRE = MethodTypeDesc.of(ConstantDescs.CD_Object, ConstantDescs.CD_String, ConstantDescs.CD_Object, OBJECTS);

    private final Map<String, List<Hook>> byClass = new LinkedHashMap<>();
    /** Hook id to "ok" or why it is off. A hook with no entry waits for its class to load. */
    private final Map<String, String> state = new ConcurrentHashMap<>();

    public void add(Hook h) { byClass.computeIfAbsent(h.target.owner(), k -> new ArrayList<>()).add(h); }

    public boolean wants(String internalName) { return byClass.containsKey(internalName); }

    public Map<String, String> state() { return state; }

    /** The bytes to define. Any failure gives back the last good version, at worst the original. */
    public byte[] transform(String internalName, byte[] original, ClassLoader supers) {
        List<Hook> hooks = byClass.get(internalName);
        if (hooks == null) return original;
        byte[] good = original;
        for (Hook h : hooks) {
            try {
                ClassFile cf = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                    ClassHierarchyResolver.ofResourceParsing(supers).orElse(ClassHierarchyResolver.defaultResolver())));
                byte[] next = apply(cf, good, h);
                List<VerifyError> errors = cf.verify(next);
                if (!errors.isEmpty() && cf.verify(good).isEmpty()) throw errors.getFirst();
                good = next;
                state.put(h.id, "ok");
            } catch (Throwable t) {
                state.put(h.id, "could not be placed in " + h.target + ": " + t);
            }
        }
        return good;
    }

    private static byte[] apply(ClassFile cf, byte[] bytes, Hook h) {
        boolean[] seen = {false};
        MethodTypeDesc type = MethodTypeDesc.ofDescriptor(h.target.desc());
        byte[] out = cf.transformClass(cf.parse(bytes), ClassTransform.transformingMethods(
            m -> m.methodName().equalsString(h.target.name()) && m.methodType().equalsString(h.target.desc()), (mb, me) -> {
                if (!(me instanceof java.lang.classfile.CodeModel code)) { mb.with(me); return; }
                seen[0] = true;
                boolean isStatic = (code.parent().orElseThrow().flags().flagsMask() & 8) != 0;
                mb.transformCode(code, h.at == At.ENTER ? new CodeTransform() {
                    @Override public void atStart(CodeBuilder b) {
                        int given = h.args ? b.allocateLocal(TypeKind.REFERENCE) : -1;
                        call(b, h.id, isStatic, type, true, given);
                        if (h.cancel) {
                            Label go = b.newLabel();
                            b.dup().ifnull(go);
                            unbox(b, type.returnType());
                            b.labelBinding(go);
                        }
                        b.pop();
                        if (h.args) takeBack(b, isStatic, type, given);
                    }
                    @Override public void accept(CodeBuilder b, CodeElement e) { b.with(e); }
                } : (b, e) -> {
                    if (e instanceof ReturnInstruction && h.result) result(b, h.id, isStatic, type.returnType());
                    else if (e instanceof ReturnInstruction) { call(b, h.id, isStatic, type, false, -1); b.pop(); }
                    b.with(e);
                });
            }));
        if (!seen[0]) throw new IllegalStateException("the method has no code");
        return out;
    }

    /** At an exit the argument slots may hold something else by then, so only {@code this} is passed. */
    private static void call(CodeBuilder b, String id, boolean isStatic, MethodTypeDesc type, boolean args, int keep) {
        b.ldc(id);
        if (isStatic) b.aconst_null(); else b.aload(0);
        if (!args) b.aconst_null();
        else {
            b.loadConstant(type.parameterCount()).anewarray(ConstantDescs.CD_Object);
            int slot = isStatic ? 0 : 1;
            for (int i = 0; i < type.parameterCount(); i++) {
                ClassDesc p = type.parameterType(i);
                TypeKind k = TypeKind.from(p);
                b.dup().loadConstant(i).loadLocal(k, slot);
                box(b, p);
                b.aastore();
                slot += k.slotSize();
            }
            if (keep >= 0) b.dup().astore(keep);
        }
        b.invokestatic(HOOKS, "fire", FIRE);
    }

    /** The runtime has checked the types by now. */
    private static void takeBack(CodeBuilder b, boolean isStatic, MethodTypeDesc type, int from) {
        int slot = isStatic ? 0 : 1;
        for (int i = 0; i < type.parameterCount(); i++) {
            ClassDesc p = type.parameterType(i);
            TypeKind k = TypeKind.from(p);
            b.aload(from).loadConstant(i).aaload();
            if (p.isPrimitive()) { ClassDesc box = box(p); b.checkcast(box).invokevirtual(box, p.displayName() + "Value", MethodTypeDesc.of(p)); }
            else b.checkcast(p);
            b.storeLocal(k, slot);
            slot += k.slotSize();
        }
    }

    /** With the value to return on the stack: the hook sees it as its only argument. */
    private static void result(CodeBuilder b, String id, boolean isStatic, ClassDesc r) {
        TypeKind k = TypeKind.from(r);
        int value = b.allocateLocal(k);
        b.storeLocal(k, value).ldc(id);
        if (isStatic) b.aconst_null(); else b.aload(0);
        b.loadConstant(1).anewarray(ConstantDescs.CD_Object).dup().loadConstant(0).loadLocal(k, value);
        box(b, r);
        Label same = b.newLabel();
        b.aastore().invokestatic(HOOKS, "fire", FIRE).dup().ifnull(same);
        unbox(b, r);
        b.labelBinding(same).pop().loadLocal(k, value);
    }

    private static void box(CodeBuilder b, ClassDesc p) {
        if (p.isPrimitive()) { ClassDesc box = box(p); b.invokestatic(box, "valueOf", MethodTypeDesc.of(box, p)); }
    }

    private static void unbox(CodeBuilder b, ClassDesc r) {
        if (r.equals(ConstantDescs.CD_void)) { b.pop().return_(); return; }
        if (!r.isPrimitive()) { b.checkcast(r).areturn(); return; }
        ClassDesc box = box(r);
        b.checkcast(box).invokevirtual(box, r.displayName() + "Value", MethodTypeDesc.of(r)).return_(TypeKind.from(r));
    }

    private static ClassDesc box(ClassDesc p) {
        return switch (p.descriptorString().charAt(0)) {
            case 'Z' -> ConstantDescs.CD_Boolean; case 'B' -> ConstantDescs.CD_Byte; case 'C' -> ConstantDescs.CD_Character;
            case 'S' -> ConstantDescs.CD_Short; case 'I' -> ConstantDescs.CD_Integer; case 'J' -> ConstantDescs.CD_Long;
            case 'F' -> ConstantDescs.CD_Float; default -> ConstantDescs.CD_Double;
        };
    }
}
