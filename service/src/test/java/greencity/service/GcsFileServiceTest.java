package greencity.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.Storage;
import greencity.exception.exceptions.BadRequestException;
import greencity.exception.exceptions.ImageUrlParseException;
import greencity.exception.exceptions.NotSavedException;
import greencity.properties.FileStorageProperties;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

@ExtendWith(MockitoExtension.class)
class GcsFileServiceTest {
    private static final String BUCKET = "gc-dev-user-files";
    private static final String BASE = "https://storage.googleapis.com";

    @Mock
    private ModelMapper modelMapper;
    @Mock
    private FileStorageProperties properties;
    @Mock
    private ObjectProvider<Storage> storageProvider;
    @Mock
    private Storage storage;
    @Mock
    private MultipartFile multipartFile;

    @InjectMocks
    private GcsFileService service;

    private void enabled() {
        when(storageProvider.getIfAvailable()).thenReturn(storage);
        when(properties.getBucket()).thenReturn(BUCKET);
        when(properties.getPublicUrl()).thenReturn(BASE);
    }

    @Test
    void upload_storesObjectAndReturnsPublicUrl() throws IOException {
        enabled();
        when(properties.getPrefix()).thenReturn("avatars/");
        MultipartFile file = new MockMultipartFile("file", "Me Photo.PNG", "image/png",
            "data".getBytes(StandardCharsets.UTF_8));

        String url = service.upload(file);

        ArgumentCaptor<BlobInfo> info = ArgumentCaptor.forClass(BlobInfo.class);
        verify(storage).createFrom(info.capture(), any(InputStream.class));
        assertEquals(BUCKET, info.getValue().getBucket());
        assertEquals("image/png", info.getValue().getContentType());
        assertTrue(info.getValue().getName().matches("avatars/[0-9a-f-]{36}\\.png"));
        assertEquals(BASE + "/" + BUCKET + "/" + info.getValue().getName(), url);
    }

    @Test
    void upload_dropsSuspiciousExtension() throws IOException {
        enabled();
        when(properties.getPrefix()).thenReturn("");
        MultipartFile file = new MockMultipartFile("file", "a.p/../ng", "image/png", new byte[] {1});

        service.upload(file);

        ArgumentCaptor<BlobInfo> info = ArgumentCaptor.forClass(BlobInfo.class);
        verify(storage).createFrom(info.capture(), any(InputStream.class));
        assertTrue(info.getValue().getName().matches("[0-9a-f-]{36}"));
    }

    @Test
    void upload_listOfFiles_returnsUrlPerFile() {
        enabled();
        when(properties.getPrefix()).thenReturn("");
        List<MultipartFile> files = List.of(
            new MockMultipartFile("a", "a.jpg", "image/jpeg", new byte[] {1}),
            new MockMultipartFile("b", "b.jpg", "image/jpeg", new byte[] {2}));

        List<String> urls = service.upload(files);

        assertEquals(2, urls.size());
        urls.forEach(url -> assertTrue(url.startsWith(BASE + "/" + BUCKET + "/")));
    }

    @Test
    void upload_ioError_throwsNotSavedException() throws IOException {
        when(storageProvider.getIfAvailable()).thenReturn(storage);
        when(properties.getBucket()).thenReturn(BUCKET);
        when(properties.getPrefix()).thenReturn("");
        when(multipartFile.getOriginalFilename()).thenReturn("file.jpg");
        when(multipartFile.getInputStream()).thenThrow(new IOException("error"));

        assertThrows(NotSavedException.class, () -> service.upload(multipartFile));
    }

    @Test
    void upload_storageDisabled_throwsNotSavedException() {
        when(storageProvider.getIfAvailable()).thenReturn(null);

        assertThrows(NotSavedException.class, () -> service.upload(multipartFile));
    }

    @Test
    void delete_ownLink_deletesObject() {
        enabled();
        when(properties.isEnabled()).thenReturn(true);

        service.delete(BASE + "/" + BUCKET + "/avatars/abc.png");

        verify(storage).delete(BlobId.of(BUCKET, "avatars/abc.png"));
    }

    @Test
    void delete_foreignLink_isSkipped() {
        when(properties.isEnabled()).thenReturn(true);
        when(properties.getBucket()).thenReturn(BUCKET);
        when(properties.getPublicUrl()).thenReturn(BASE);

        service.delete("https://greencity.blob.core.windows.net/allfiles/abc.png");

        verify(storageProvider, never()).getIfAvailable();
    }

    @Test
    void delete_storageDisabled_isSkipped() {
        when(properties.isEnabled()).thenReturn(false);

        service.delete(BASE + "/" + BUCKET + "/abc.png");

        verify(storageProvider, never()).getIfAvailable();
    }

    @Test
    void delete_invalidUrl_throwsImageUrlParseException() {
        when(properties.isEnabled()).thenReturn(true);
        when(properties.getBucket()).thenReturn(BUCKET);
        when(properties.getPublicUrl()).thenReturn(BASE);

        assertThrows(ImageUrlParseException.class, () -> service.delete(":::://not-a-valid-uri"));
    }

    @Test
    void deleteAll_deletesEveryOwnLink() {
        enabled();
        when(properties.isEnabled()).thenReturn(true);

        service.deleteAll(List.of(BASE + "/" + BUCKET + "/a.png", BASE + "/" + BUCKET + "/b.png"));

        verify(storage).delete(BlobId.of(BUCKET, "a.png"));
        verify(storage).delete(BlobId.of(BUCKET, "b.png"));
    }

    @Test
    void convertToMultipartImage_returnsMappedFile() {
        MultipartFile file = new MockMultipartFile("Image", "Image".getBytes(StandardCharsets.UTF_8));
        when(modelMapper.map("Image", MultipartFile.class)).thenReturn(file);

        assertEquals(file, service.convertToMultipartImage("Image"));
    }

    @Test
    void convertToMultipartImage_mapperFails_throwsBadRequestException() {
        when(modelMapper.map("Image", MultipartFile.class)).thenThrow(new IllegalArgumentException("bad"));

        assertThrows(BadRequestException.class, () -> service.convertToMultipartImage("Image"));
    }
}
