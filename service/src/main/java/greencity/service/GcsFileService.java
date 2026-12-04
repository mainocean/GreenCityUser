package greencity.service;

import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import greencity.constant.ErrorMessage;
import greencity.exception.exceptions.BadRequestException;
import greencity.exception.exceptions.ImageUrlParseException;
import greencity.exception.exceptions.NotSavedException;
import greencity.properties.FileStorageProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores user files (avatars, social network images) in a public-read Google
 * Cloud Storage bucket. The returned link is permanent, so it is safe to keep
 * in the database. Object names are random, the original file name is not used.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GcsFileService implements FileService {
    private final ModelMapper modelMapper;
    private final FileStorageProperties properties;
    private final ObjectProvider<Storage> storageProvider;

    /**
     * {@inheritDoc}
     */
    @Override
    public String upload(MultipartFile file) {
        return upload(List.of(file)).getFirst();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<String> upload(List<MultipartFile> files) {
        Storage storage = storage();
        String bucket = properties.getBucket();
        return files.stream()
            .map(file -> {
                String objectName = properties.getPrefix() + UUID.randomUUID() + extension(file);
                BlobInfo blobInfo = BlobInfo.newBuilder(BlobId.of(bucket, objectName))
                    .setContentType(file.getContentType())
                    .build();
                try (InputStream in = file.getInputStream()) {
                    storage.createFrom(blobInfo, in);
                } catch (IOException e) {
                    throw new NotSavedException(ErrorMessage.FILE_NOT_SAVED);
                }
                return properties.getPublicUrl() + "/" + bucket + "/" + objectName;
            })
            .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public MultipartFile convertToMultipartImage(String image) {
        try {
            return modelMapper.map(image, MultipartFile.class);
        } catch (Exception e) {
            throw new BadRequestException(ErrorMessage.MULTIPART_FILE_BAD_REQUEST + image);
        }
    }

    /**
     * {@inheritDoc} Links that do not point to this bucket (for example, old Azure
     * links still stored in the database) are skipped, and so is every link while
     * file storage is disabled.
     */
    @Override
    public void delete(String path) {
        if (!properties.isEnabled()) {
            log.warn("File storage is disabled, skip deleting: {}", path);
            return;
        }
        String bucketUrl = properties.getPublicUrl() + "/" + properties.getBucket() + "/";
        URI uri;
        try {
            uri = new URI(path);
        } catch (URISyntaxException e) {
            throw new ImageUrlParseException(ErrorMessage.PARSING_URL_FAILED + path);
        }
        if (!path.startsWith(bucketUrl)) {
            log.warn("Skip deleting a file outside the bucket: {}", path);
            return;
        }
        String objectName = uri.getPath().substring(URI.create(bucketUrl).getPath().length());
        storage().delete(BlobId.of(properties.getBucket(), objectName));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteAll(List<String> paths) {
        paths.forEach(this::delete);
    }

    private Storage storage() {
        Storage storage = storageProvider.getIfAvailable();
        if (storage == null) {
            throw new NotSavedException(ErrorMessage.FILE_STORAGE_DISABLED + "set GREENCITY_FILES_ENABLED=true");
        }
        return storage;
    }

    private static String extension(MultipartFile file) {
        String extension = StringUtils.getFilenameExtension(file.getOriginalFilename());
        if (extension == null || !extension.matches("[A-Za-z0-9]{1,10}")) {
            return "";
        }
        return "." + extension.toLowerCase();
    }
}
