package greencity.properties;

import greencity.constant.ErrorMessage;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Settings for user files in Google Cloud Storage. Values are read from the
 * environment on every call, like the other *Properties classes. The bucket is
 * validated only when file storage is enabled, so the application starts
 * without any cloud configuration.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FileStorageProperties {
    static final String ENABLED = "greencity.files.enabled";
    static final String BUCKET = "greencity.files.gcs.bucket";
    static final String PREFIX = "greencity.files.gcs.prefix";
    static final String PUBLIC_URL = "greencity.files.public-url";
    static final String DEFAULT_PUBLIC_URL = "https://storage.googleapis.com";

    private final Environment environment;

    /**
     * Fails fast at startup when file storage is enabled without a bucket.
     */
    @PostConstruct
    public void validateProperties() {
        if (isEnabled()) {
            getBucket();
            log.info("File storage properties validated successfully.");
        } else {
            log.info("File storage in GCS is disabled.");
        }
    }

    public boolean isEnabled() {
        return environment.getProperty(ENABLED, Boolean.class, false);
    }

    /**
     * Returns the GCS bucket for user files.
     *
     * @return bucket name
     * @throws IllegalStateException when the bucket is not configured
     */
    public String getBucket() {
        String bucket = environment.getProperty(BUCKET);
        if (!StringUtils.hasText(bucket)) {
            log.error(ErrorMessage.FILES_BUCKET_NOT_SET);
            throw new IllegalStateException(ErrorMessage.FILES_BUCKET_NOT_SET);
        }
        return bucket;
    }

    public String getPrefix() {
        return environment.getProperty(PREFIX, "");
    }

    /**
     * Returns the base URL the public links are built from, without a trailing
     * slash.
     *
     * @return base URL, {@code https://storage.googleapis.com} by default
     */
    public String getPublicUrl() {
        String url = environment.getProperty(PUBLIC_URL);
        if (!StringUtils.hasText(url)) {
            return DEFAULT_PUBLIC_URL;
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
