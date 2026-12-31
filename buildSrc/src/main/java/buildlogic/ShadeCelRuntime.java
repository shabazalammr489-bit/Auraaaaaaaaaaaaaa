package buildlogic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

@CacheableTask
public abstract class ShadeCelRuntime extends DefaultTask {
    private static final String RELOCATION_PREFIX = "Shabaz/aura/ai/celshaded/";

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getInputJars();

    @OutputFile
    public abstract RegularFileProperty getOutputJar();

    @TaskAction
    public void shade() throws IOException {
        var inputJars = getInputJars().getFiles().stream().sorted().toList();
        Set<String> shadedClasses = new LinkedHashSet<>();
        for (var jar : inputJars) {
            try (ZipFile zip = new ZipFile(jar)) {
                var contents = zip.entries();
                while (contents.hasMoreElements()) {
                    String name = contents.nextElement().getName();
                    if (name.endsWith(".class") && !name.startsWith("META-INF/versions/") &&
                        !name.endsWith("module-info.class")) {
                        shadedClasses.add(name.substring(0, name.length() - ".class".length()));
                    }
                }
            }
        }
        Map<String, byte[]> entries = new LinkedHashMap<>();
        Map<String, String> classOrigins = new LinkedHashMap<>();
        for (var jar : inputJars) {
            try (ZipFile zip = new ZipFile(jar)) {
                var contents = zip.entries();
                while (contents.hasMoreElements()) {
                    ZipEntry entry = contents.nextElement();
                    String name = entry.getName();
                    if (entry.isDirectory() || name.equals("META-INF/MANIFEST.MF") ||
                        name.startsWith("META-INF/versions/") ||
                        name.endsWith(".SF") || name.endsWith(".RSA") ||
                        name.endsWith(".DSA") || name.endsWith("module-info.class")) {
                        continue;
                    }
                    byte[] bytes;
                    try (var input = zip.getInputStream(entry)) {
                        bytes = input.readAllBytes();
                    }

                    String targetName;
                    byte[] targetBytes;
                    if (name.endsWith(".class")) {
                        ClassReader reader = new ClassReader(bytes);
                        ClassWriter writer = new ClassWriter(0);
                        Remapper remapper = new Remapper() {
                            @Override
                            public String map(String internalName) {
                                return shadedClasses.contains(internalName)
                                    ? RELOCATION_PREFIX + internalName
                                    : internalName;
                            }
                        };
                        reader.accept(new ClassRemapper(writer, remapper), 0);
                        targetName = RELOCATION_PREFIX + reader.getClassName() + ".class";
                        String previous = classOrigins.putIfAbsent(targetName, jar.getName());
                        if (previous != null) {
                            throw new GradleException("Duplicate class while shading CEL: " +
                                targetName + " in " + previous + " and " + jar.getName());
                        }
                        targetBytes = writer.toByteArray();
                    } else if (name.startsWith("META-INF/services/")) {
                        String serviceName = name.substring("META-INF/services/".length());
                        String serviceClass = serviceName.replace('.', '/');
                        String relocatedService = shadedClasses.contains(serviceClass)
                            ? RELOCATION_PREFIX + serviceClass
                            : serviceClass;
                        targetName = "META-INF/services/" + relocatedService.replace('/', '.');
                        StringBuilder text = new StringBuilder();
                        for (String line : new String(bytes, StandardCharsets.UTF_8).split("\\R")) {
                            String implementation = line.substring(0, line.indexOf('#') >= 0
                                ? line.indexOf('#') : line.length()).trim();
                            if (!implementation.isEmpty()) {
                                String implementationClass = implementation.replace('.', '/');
                                if (shadedClasses.contains(implementationClass)) {
                                    line = line.replace(implementation, (RELOCATION_PREFIX +
                                        implementationClass).replace('/', '.'));
                                }
                            }
                            if (text.length() > 0) text.append('\n');
                            text.append(line);
                        }
                        targetBytes = text.toString().getBytes(StandardCharsets.UTF_8);
                    } else if (name.startsWith("google/protobuf/")) {
                        targetName = RELOCATION_PREFIX + name;
                        targetBytes = bytes;
                    } else {
                        targetName = name;
                        targetBytes = bytes;
                    }

                    if (targetName.startsWith("META-INF/services/") && entries.containsKey(targetName)) {
                        Set<String> lines = new LinkedHashSet<>();
                        for (String line : new String(entries.get(targetName), StandardCharsets.UTF_8).split("\\R")) {
                            lines.add(line);
                        }
                        for (String line : new String(targetBytes, StandardCharsets.UTF_8).split("\\R")) {
                            lines.add(line);
                        }
                        entries.put(targetName, String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
                    } else {
                        entries.putIfAbsent(targetName, targetBytes);
                    }
                }
            }
        }

        var output = getOutputJar().get().getAsFile();
        output.getParentFile().mkdirs();
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(output.toPath()))) {
            for (var entry : entries.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setTime(0L);
                zip.putNextEntry(zipEntry);
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
    }
}
