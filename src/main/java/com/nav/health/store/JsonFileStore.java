package com.nav.health.store;

import com.nav.health.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;

/** Saves a list of records as a JSON array in a file. Writes go to a temp file first, then replace the old one. */
public final class JsonFileStore<T extends Json.JsonWritable> {
    private final Path file;
    private final Function<Map<String, Object>, T> reader;

    public JsonFileStore(Path file, Function<Map<String, Object>, T> reader) {
        this.file = file;
        this.reader = reader;
    }

    @SuppressWarnings("unchecked")
    public List<T> load() {
        List<T> out = new ArrayList<>();
        if (!Files.exists(file)) return out;
        try {
            Object parsed = Json.parse(Files.readString(file, StandardCharsets.UTF_8));
            if (parsed instanceof List<?> list)
                for (Object o : list) if (o instanceof Map) out.add(reader.apply((Map<String, Object>) o));
        } catch (Exception e) {
            System.err.println("[store] Could not read " + file + ": " + e.getMessage() + " — starting empty.");
        }
        return out;
    }

    public void save(List<T> items) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            List<Object> raw = new ArrayList<>();
            for (T t : items) raw.add(t.toJson());
            Files.writeString(tmp, Json.write(raw), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new RuntimeException("Could not save " + file + ": " + e.getMessage(), e);
        }
    }
}
