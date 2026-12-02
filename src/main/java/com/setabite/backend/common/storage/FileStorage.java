package com.setabite.backend.common.storage;

import org.springframework.core.io.Resource;
import java.io.IOException;
import java.io.InputStream;

public interface FileStorage {
    /** File save karke uski key return karta hai */
    String save(InputStream in, String extension) throws IOException;
    Resource load(String key);
    void delete(String key);
}
