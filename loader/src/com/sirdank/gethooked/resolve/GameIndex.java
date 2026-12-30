package com.sirdank.gethooked.resolve;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.constantpool.StringEntry;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The classes of the game's class path, in memory, first jar wins (as the JVM does). Nothing is ever unpacked to disk:
 * the game has classes whose names differ only in case. Method bodies are read on first use.
 */
public final class GameIndex {

    private static final ClassFile CF = ClassFile.of(ClassFile.DebugElementsOption.DROP_DEBUG,
        ClassFile.LineNumbersOption.DROP_LINE_NUMBERS);

    public record Ref(String owner, String name, String desc) {
        @Override public String toString() { return owner + "." + name + desc; }
    }

    /** What a method body mentions, in code order. */
    public record Body(List<String> strings, List<Object> numbers, List<Ref> calls, List<Ref> reads, List<Ref> writes,
                       List<String> types, int size) {
        static final Body EMPTY = new Body(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), 0);
    }

    public static final class Field {
        public final Type owner;
        public final String name, desc;
        public final int access;

        Field(Type owner, FieldModel m) {
            this.owner = owner;
            name = m.fieldName().stringValue();
            desc = m.fieldType().stringValue();
            access = m.flags().flagsMask();
        }

        public Ref ref() { return new Ref(owner.name, name, desc); }
    }

    public static final class Method {
        public final Type owner;
        public final String name, desc;
        public final int access;
        private MethodModel model;
        private Body body;

        Method(Type owner, MethodModel m) {
            this.owner = owner;
            name = m.methodName().stringValue();
            desc = m.methodType().stringValue();
            access = m.flags().flagsMask();
            model = m;
        }

        public Ref ref() { return new Ref(owner.name, name, desc); }

        public synchronized Body body() {
            if (body == null) {
                body = read(model);
                model = null;
            }
            return body;
        }

        private static Body read(MethodModel m) {
            CodeModel code = m.code().orElse(null);
            if (code == null) return Body.EMPTY;
            Body b = new Body(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>(), 0);
            int size = 0;
            for (CodeElement e : code) {
                if (!(e instanceof java.lang.classfile.Instruction)) continue;
                size++;
                switch (e) {
                    case ConstantInstruction c -> {
                        Object v = c.constantValue();
                        if (v instanceof String s) b.strings.add(s);
                        else if (v instanceof Number) b.numbers.add(v);
                        else if (v instanceof java.lang.constant.ClassDesc d) b.types.add(internal(d.descriptorString()));
                    }
                    case InvokeInstruction i ->
                        b.calls.add(new Ref(i.owner().asInternalName(), i.name().stringValue(), i.type().stringValue()));
                    case FieldInstruction f -> {
                        Ref r = new Ref(f.owner().asInternalName(), f.name().stringValue(), f.type().stringValue());
                        (f.opcode().name().startsWith("PUT") ? b.writes : b.reads).add(r);
                    }
                    case NewObjectInstruction n -> b.types.add(n.className().asInternalName());
                    case TypeCheckInstruction t -> b.types.add(t.type().asInternalName());
                    default -> { }
                }
            }
            return new Body(b.strings, b.numbers, b.calls, b.reads, b.writes, b.types, size);
        }
    }

    public static final class Type {
        public final String name, superName;
        public final List<String> interfaces = new ArrayList<>();
        public final int access;
        private ClassModel model;
        private List<Field> fields;
        private List<Method> methods;
        private Set<String> strings;

        Type(ClassModel m) {
            model = m;
            name = m.thisClass().asInternalName();
            superName = m.superclass().map(ClassEntry::asInternalName).orElse(null);
            for (ClassEntry i : m.interfaces()) interfaces.add(i.asInternalName());
            access = m.flags().flagsMask();
        }

        public synchronized List<Field> fields() {
            if (fields == null) {
                fields = new ArrayList<>();
                for (FieldModel f : model.fields()) fields.add(new Field(this, f));
            }
            return fields;
        }

        public synchronized List<Method> methods() {
            if (methods == null) {
                methods = new ArrayList<>();
                for (MethodModel m : model.methods()) methods.add(new Method(this, m));
            }
            return methods;
        }

        /** String constants anywhere in the class, straight from the constant pool. */
        public synchronized Set<String> strings() {
            if (strings == null) {
                strings = new HashSet<>();
                for (PoolEntry e : model.constantPool()) if (e instanceof StringEntry s) strings.add(s.stringValue());
            }
            return strings;
        }

        public String pkg() {
            int i = name.lastIndexOf('/');
            return i < 0 ? "" : name.substring(0, i);
        }

        @Override public String toString() { return name; }
    }

    private final Map<String, Type> types = new LinkedHashMap<>(12000);

    public static GameIndex of(List<Path> jars) throws IOException {
        GameIndex index = new GameIndex();
        for (Path jar : jars) if (Files.isRegularFile(jar)) index.add(jar);
        return index;
    }

    private void add(Path jar) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            List<ZipEntry> entries = new ArrayList<>();
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                ZipEntry z = e.nextElement();
                if (z.getName().endsWith(".class") && !z.getName().startsWith("META-INF/")) entries.add(z);
            }
            List<Type> parsed = entries.parallelStream().map(z -> {
                try (InputStream in = zip.getInputStream(z)) {
                    byte[] bytes = in.readAllBytes();
                    return new Type(CF.parse(bytes));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                } catch (IllegalArgumentException e) {
                    return null; // not a class file we can read: it can never match
                }
            }).toList();
            for (Type t : parsed) if (t != null && !t.name.equals("module-info")) types.putIfAbsent(t.name, t);
        }
    }

    public Type get(String internalName) { return types.get(internalName); }

    public Collection<Type> all() { return types.values(); }

    /** True when {@code name} is {@code ancestor} or below it, as far as the indexed classes tell. */
    public boolean isA(String name, String ancestor) {
        for (String n = name; n != null; ) {
            if (n.equals(ancestor)) return true;
            Type t = types.get(n);
            if (t == null) return false;
            for (String i : t.interfaces) if (isA(i, ancestor)) return true;
            n = t.superName;
        }
        return false;
    }

    static String internal(String desc) {
        return desc.startsWith("L") ? desc.substring(1, desc.length() - 1) : desc;
    }
}
