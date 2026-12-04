package greencity.config;

import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Google Cloud Storage client for user files. Uses Application Default
 * Credentials: Workload Identity on GKE, {@code gcloud auth
 * application-default login} locally. No key files.
 */
@Configuration
public class FileStorageConfig {
    /**
     * Creates the Storage client only when file storage is enabled.
     *
     * @return {@link Storage}
     */
    @Bean
    @ConditionalOnProperty(name = "greencity.files.enabled", havingValue = "true")
    public Storage storage() {
        return StorageOptions.getDefaultInstance().getService();
    }
}
