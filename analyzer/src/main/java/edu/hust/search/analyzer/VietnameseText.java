package edu.hust.search.analyzer;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Locale;

/** NFC normalization and Vietnamese word segmentation via the VnCoreNLP 1.2 API. */
public final class VietnameseText implements AutoCloseable {
    private final URLClassLoader loader;
    private final Object pipeline;
    private final Constructor<?> annotationConstructor;
    private final Method annotate;
    private final Method printToFile;

    public VietnameseText(Path jarPath) throws IOException {
        Path jar = jarPath.toAbsolutePath().normalize();
        if (!Files.isRegularFile(jar)) {
            throw new IOException("VnCoreNLP jar not found: " + jar +
                    ". Set VNCORENLP_JAR or place VnCoreNLP-1.2.jar in the project root.");
        }
        try {
            loader = new URLClassLoader(new java.net.URL[]{jar.toUri().toURL()},
                    ClassLoader.getPlatformClassLoader());
            Class<?> pipelineClass = loader.loadClass("vn.pipeline.VnCoreNLP");
            Class<?> annotationClass = loader.loadClass("vn.pipeline.Annotation");
            pipeline = pipelineClass.getConstructor(String[].class)
                    .newInstance((Object) new String[]{"wseg"});
            annotationConstructor = annotationClass.getConstructor(String.class);
            annotate = pipelineClass.getMethod("annotate", annotationClass);
            printToFile = pipelineClass.getMethod("printToFile", annotationClass, PrintStream.class);
        } catch (ReflectiveOperationException e) {
            throw new IOException("Cannot initialize VnCoreNLP. Ensure the matching models/ folder " +
                    "is beside the jar and the VnCoreNLP 1.2 distribution is complete.", e);
        }
    }

    public static String normalize(String value) {
        return value == null ? "" : Normalizer.normalize(value, Normalizer.Form.NFC).strip();
    }

    /** Return VnCoreNLP segmented words with underscores retained between syllables. */
    public String segment(String value) throws IOException {
        String normalized = normalize(value);
        if (normalized.isEmpty()) return "";
        try {
            Object annotation = annotationConstructor.newInstance(normalized);
            annotate.invoke(pipeline, annotation);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (PrintStream output = new PrintStream(bytes, true, java.nio.charset.StandardCharsets.UTF_8)) {
                printToFile.invoke(pipeline, annotation, output);
            }
            StringBuilder words = new StringBuilder();
            for (String line : bytes.toString(java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
                String[] columns = line.split("\\t");
                if (columns.length < 2 || !columns[0].strip().matches("\\d+")) continue;
                String word = columns[1].strip();
                if (!word.isEmpty()) {
                    if (!words.isEmpty()) words.append(' ');
                    words.append(word.toLowerCase(Locale.ROOT));
                }
            }
            return words.toString();
        } catch (ReflectiveOperationException e) {
            throw new IOException("VnCoreNLP failed to segment text", e);
        }
    }

    @Override public void close() throws IOException { loader.close(); }
}
