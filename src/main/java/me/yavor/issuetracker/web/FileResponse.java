package me.yavor.issuetracker.web;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * The answer for the bytes of an uploaded file (an attachment, a logo). Whatever the file holds, the browser may not
 * treat it as a page: the type is the one stored after checking the bytes, sniffing is off (Spring Security's default
 * header) and a content security policy forbids running anything from it.
 */
public final class FileResponse {
    private static final String CONTENT_SECURITY_POLICY = "default-src 'none'; sandbox";

    private FileResponse() {
    }

    /** @param disposition how the browser handles the file (show or download), or null to leave it to the type */
    public static ResponseEntity<byte[]> of(String contentType, byte[] bytes, ContentDisposition disposition,
                                            CacheControl cache) {
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .contentLength(bytes.length)
                .header("Content-Security-Policy", CONTENT_SECURITY_POLICY)
                .cacheControl(cache);

        if (disposition != null) {
            response.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
        }

        return response.body(bytes);
    }
}
