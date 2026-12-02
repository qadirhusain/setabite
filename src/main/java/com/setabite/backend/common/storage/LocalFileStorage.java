package com.setabite.backend.common.storage;

import com.setabite.backend.common.exception.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@Component
public class LocalFileStorage implements FileStorage {

    private final Path root;

    public LocalFileStorage(@Value("${app.storage.local-dir:./private-uploads}") String dir)
            throws IOException {
        this.root = Path.of(dir).toAbsolutePath().normalize();
        Files.createDirectories(root);
    }

    @Override
    public String save(InputStream in, String extension) throws IOException {
        String key = UUID.randomUUID() + extension;      // naam hum banate hain, user ka nahi
        Files.copy(in, root.resolve(key));
        return key;
    }

    @Override
    public Resource load(String key) {
        Path p = root.resolve(key).normalize();
        if (!p.startsWith(root) || !Files.exists(p)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "File nahi mili");
        }
        return new FileSystemResource(p);
    }

    @Override
    public void delete(String key) {
        try {
            Path p = root.resolve(key).normalize();
            if (p.startsWith(root)) Files.deleteIfExists(p);
        } catch (IOException ignored) {
            // purani file reh gayi to bhi kuch bigadta nahi
        }
    }
}
