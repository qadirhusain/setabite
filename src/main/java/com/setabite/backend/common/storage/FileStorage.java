package com.setabite.backend.common.storage;

import org.springframework.core.io.Resource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.io.InputStream;

public interface FileStorage {
    /** File save karke uski key return karta hai */
    String save(InputStream in, String extension) throws IOException;
    Resource load(String key);
    void delete(String key);

    /** DB transaction commit hone ke baad hi file hatao (rollback par purani file bachi rehti hai) */
    default void deleteAfterCommit(String key) {
        if (key == null) return;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    delete(key);
                }
            });
        } else {
            delete(key);
        }
    }

    /** Transaction rollback ho to abhi save hui nayi file hata do (orphan file na bache) */
    default void deleteIfRolledBack(String key) {
        if (key == null || !TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) delete(key);
            }
        });
    }
}
