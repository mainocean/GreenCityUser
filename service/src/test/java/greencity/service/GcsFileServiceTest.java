package greencity.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0};
    private static final byte[] GIF = {'G', 'I', 'F', '8', '9', 'a', 0};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P', 0};

    @Test
    void upload_storesObjectAndReturnsPublicUrl() {
        enabled();
        when(properties.getPrefix()).thenReturn("avatars/");
        MultipartFile file = new MockMultipartFile("file", "Me Photo.PNG", "image/png", PNG);

        String url = service.upload(file);

        ArgumentCaptor<BlobInfo> info = ArgumentCaptor.forClass(BlobInfo.class);
        verify(storage).create(info.capture(), eq(PNG));
        assertEquals(BUCKET, info.getValue().getBucket());
        assertEquals("image/png", info.getValue().getContentType());
        assertTrue(info.getValue().getName().matches("avatars/[0-9a-f-]{36}\\.png"));
        assertEquals(BASE + "/" + BUCKET + "/" + info.getValue().getName(), url);
    }

    @ParameterizedTest
    @MethodSource("images")
    void upload_typeComesFromContentNotFromClient(byte[] content, String contentType, String extension) {
        enabled();
        when(properties.getPrefix()).thenReturn("");
        MultipartFile file = new MockMultipartFile("file", "evil.html", "text/html", content);

        service.upload(file);

        ArgumentCaptor<BlobInfo> info = ArgumentCaptor.forClass(BlobInfo.class);
        verify(storage).create(info.capture(), eq(content));
        assertEquals(contentType, info.getValue().getContentType());
        assertTrue(info.getValue().getName().endsWith("." + extension));
    }

    static Stream<Arguments> images() {
        return Stream.of(
            Arguments.of(PNG, "image/png", "png"),
            Arguments.of(JPEG, "image/jpeg", "jpg"),
            Arguments.of(GIF, "image/gif", "gif"),
            Arguments.of(WEBP, "image/webp", "webp"));
    }

    @ParameterizedTest
    @MethodSource("notImages")
    void upload_notAnImage_throwsBadRequestAndStoresNothing(byte[] content) {
        when(storageProvider.getIfAvailable()).thenReturn(storage);
        when(properties.getBucket()).thenReturn(BUCKET);
        MultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", content);

        assertThrows(BadRequestException.class, () -> service.upload(file));
        verify(storage, never()).create(any(BlobInfo.class), any(byte[].class));
    }

    static Stream<Arguments> notImages() {
        return Stream.of(
            Arguments.of((Object) "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)),
            Arguments.of((Object) "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8)),
            Arguments.of((Object) new byte[] {'M', 'Z', 0, 0}),
            Arguments.of((Object) new byte[] {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'A', 'V', 'E'}),
            Arguments.of((Object) new byte[] {(byte) 0x89, 'P', 'N'}),
            Arguments.of((Object) new byte[0]));
    }

    @Test
    void upload_listWithOneBadFile_storesNothing() {
        when(storageProvider.getIfAvailable()).thenReturn(storage);
        when(properties.getBucket()).thenReturn(BUCKET);
        List<MultipartFile> files = List.of(
            new MockMultipartFile("a", "a.png", "image/png", PNG),
            new MockMultipartFile("b", "b.png", "image/png", "not an image".getBytes(StandardCharsets.UTF_8)));

        assertThrows(BadRequestException.class, () -> service.upload(files));
        verify(storage, never()).create(any(BlobInfo.class), any(byte[].class));
    }

    @Test
    void upload_listOfFiles_returnsUrlPerFile() {
        enabled();
        when(properties.getPrefix()).thenReturn("");
        List<MultipartFile> files = List.of(
            new MockMultipartFile("a", "a.jpg", "image/jpeg", JPEG),
            new MockMultipartFile("b", "b.gif", "image/gif", GIF));

        List<String> urls = service.upload(files);

        assertEquals(2, urls.size());
        urls.forEach(url -> assertTrue(url.startsWith(BASE + "/" + BUCKET + "/")));
    }

    @Test
    void upload_ioError_throwsNotSavedException() throws IOException {
        when(storageProvider.getIfAvailable()).thenReturn(storage);
        when(properties.getBucket()).thenReturn(BUCKET);
        when(multipartFile.getBytes()).thenThrow(new IOException("error"));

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
