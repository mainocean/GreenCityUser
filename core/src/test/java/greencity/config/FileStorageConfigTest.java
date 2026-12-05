package greencity.config;

import com.google.cloud.NoCredentials;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Builds a real Storage client without calling GCP. It fails with
 * {@link NoSuchMethodError} when an older google-http-client overrides the
 * version google-cloud-storage needs (GC-21: the app crashed on GKE only, where
 * user files are enabled).
 */
class FileStorageConfigTest {
    @Test
    void storageClientBuildsWithTheClasspathVersions() {
        Storage storage = StorageOptions.newBuilder()
            .setProjectId("test")
            .setCredentials(NoCredentials.getInstance())
            .build()
            .getService();

        assertNotNull(storage);
    }
}
