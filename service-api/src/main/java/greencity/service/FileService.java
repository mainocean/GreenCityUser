package greencity.service;

import java.util.List;
import org.springframework.web.multipart.MultipartFile;

public interface FileService {
    /**
     * Upload file to cloud storage.
     *
     * @param file file to save.
     * @return public url of file.
     **/
    String upload(MultipartFile file);

    /**
     * Upload files to cloud storage.
     *
     * @param files list of files to save.
     * @return list of public files urls.
     **/
    List<String> upload(List<MultipartFile> files);

    /**
     * Convert string to MultipartFile.
     *
     * @param image image to convert.
     * @return MultipartFile.
     **/
    MultipartFile convertToMultipartImage(String image);

    /**
     * Delete file from cloud storage.
     *
     * @param path public file url.
     */
    void delete(String path);

    /**
     * Delete files from cloud storage.
     *
     * @param paths public file urls.
     */
    void deleteAll(List<String> paths);
}
