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
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Stores user files (avatars, social network images) in a public-read Google
 * Cloud Storage bucket. The returned link is permanent, so it is safe to keep
 * in the database. Object names are random, the original file name is not used.
 * Only images are accepted: the type is taken from the first bytes of the file,
 * never from the client, so the public bucket cannot host HTML, scripts or
 * executables.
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
        // Check every file before writing any, so a rejected batch leaves nothing
        // behind.
        List<byte[]> contents = files.stream().map(GcsFileService::readContent).toList();
        List<ImageType> types = contents.stream().map(ImageType::detect).toList();
        return IntStream.range(0, contents.size())
            .mapToObj(i -> {
                ImageType type = types.get(i);
                String objectName = properties.getPrefix() + UUID.randomUUID() + "." + type.extension;
                BlobInfo blobInfo = BlobInfo.newBuilder(BlobId.of(bucket, objectName))
                    .setContentType(type.contentType)
                    .build();
                storage.create(blobInfo, contents.get(i));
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

    private static byte[] readContent(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new NotSavedException(ErrorMessage.FILE_NOT_SAVED);
        }
    }

    /**
     * Image formats the bucket accepts, recognised by their magic bytes. SVG is
     * deliberately absent: it can carry scripts.
     */
    enum ImageType {
        PNG("png", "image/png"),
        JPEG("jpg", "image/jpeg"),
        GIF("gif", "image/gif"),
        WEBP("webp", "image/webp");

        private final String extension;
        private final String contentType;

        ImageType(String extension, String contentType) {
            this.extension = extension;
            this.contentType = contentType;
        }

        static ImageType detect(byte[] content) {
            if (startsWith(content, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
                return PNG;
            }
            if (startsWith(content, 0, 0xFF, 0xD8, 0xFF)) {
                return JPEG;
            }
            if (startsWith(content, 0, 'G', 'I', 'F', '8', '7', 'a')
                || startsWith(content, 0, 'G', 'I', 'F', '8', '9', 'a')) {
                return GIF;
            }
            if (startsWith(content, 0, 'R', 'I', 'F', 'F') && startsWith(content, 8, 'W', 'E', 'B', 'P')) {
                return WEBP;
            }
            throw new BadRequestException(ErrorMessage.FILE_NOT_IMAGE);
        }

        private static boolean startsWith(byte[] content, int offset, int... expected) {
            if (content == null || content.length < offset + expected.length) {
                return false;
            }
            for (int i = 0; i < expected.length; i++) {
                if ((content[offset + i] & 0xFF) != expected[i]) {
                    return false;
                }
            }
            return true;
        }
    }
}
