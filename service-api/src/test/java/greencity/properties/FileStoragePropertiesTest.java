package greencity.properties;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import greencity.constant.ErrorMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

@ExtendWith(MockitoExtension.class)
class FileStoragePropertiesTest {
    @Mock
    private Environment environment;

    @InjectMocks
    private FileStorageProperties properties;

    @Test
    void validateProperties_disabled_doesNotRequireBucket() {
        when(environment.getProperty(FileStorageProperties.ENABLED, Boolean.class, false)).thenReturn(false);

        assertDoesNotThrow(properties::validateProperties);
        assertFalse(properties.isEnabled());
    }

    @Test
    void validateProperties_enabledWithoutBucket_throws() {
        when(environment.getProperty(FileStorageProperties.ENABLED, Boolean.class, false)).thenReturn(true);
        when(environment.getProperty(FileStorageProperties.BUCKET)).thenReturn(" ");

        IllegalStateException ex = assertThrows(IllegalStateException.class, properties::validateProperties);
        assertEquals(ErrorMessage.FILES_BUCKET_NOT_SET, ex.getMessage());
    }

    @Test
    void validateProperties_enabledWithBucket_passes() {
        when(environment.getProperty(FileStorageProperties.ENABLED, Boolean.class, false)).thenReturn(true);
        when(environment.getProperty(FileStorageProperties.BUCKET)).thenReturn("gc-dev-user-files");

        assertDoesNotThrow(properties::validateProperties);
        assertTrue(properties.isEnabled());
        assertEquals("gc-dev-user-files", properties.getBucket());
    }

    @Test
    void getPrefix_defaultsToEmpty() {
        when(environment.getProperty(FileStorageProperties.PREFIX, "")).thenReturn("");

        assertEquals("", properties.getPrefix());
    }

    @Test
    void getPublicUrl_defaultsToGoogleStorage() {
        when(environment.getProperty(FileStorageProperties.PUBLIC_URL)).thenReturn(null);

        assertEquals("https://storage.googleapis.com", properties.getPublicUrl());
    }

    @Test
    void getPublicUrl_stripsTrailingSlash() {
        when(environment.getProperty(FileStorageProperties.PUBLIC_URL)).thenReturn("https://cdn.example.org/");

        assertEquals("https://cdn.example.org", properties.getPublicUrl());
    }
}
