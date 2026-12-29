package com.fortuneboot.rest.system;

import com.fortuneboot.service.system.AvatarStorageService;
import com.fortuneboot.service.system.AvatarStorageService.AvatarBinaryResource;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

/**
 * 免鉴权动态头像强缓存读取控制器（支持数据库 BLOB 与安全磁盘三级零 404 透明回退）。
 */
@Tag(name = "用户头像公开读取API", description = "用户头像动态读取与强缓存响应")
@RestController
@RequiredArgsConstructor
public class AvatarAccessRest {

    private static final String AVATAR_CACHE_CONTROL =
            CacheControl.maxAge(30, TimeUnit.DAYS).cachePublic().immutable().getHeaderValue();

    private final AvatarStorageService avatarStorageService;

    @Operation(summary = "读取用户头像二进制流")
    @GetMapping("/profile/avatar/{fileName}")
    public ResponseEntity<byte[]> getAvatar(@PathVariable("fileName") String fileName,
                                            HttpServletRequest request) {
        if (!AvatarStorageService.isValidSafeAvatarFileName(fileName)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .header("X-Content-Type-Options", "nosniff")
                    .build();
        }

        AvatarBinaryResource resource = avatarStorageService.loadAvatarWithFallback(fileName);
        if (resource == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .header("X-Content-Type-Options", "nosniff")
                    .build();
        }

        String ifNoneMatch = request != null ? request.getHeader(HttpHeaders.IF_NONE_MATCH) : null;
        if (matchesEtag(ifNoneMatch, resource.etag())) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .header(HttpHeaders.CACHE_CONTROL, AVATAR_CACHE_CONTROL)
                    .header(HttpHeaders.ETAG, resource.etag())
                    .header("X-Content-Type-Options", "nosniff")
                    .build();
        }

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(resource.contentType()))
                .contentLength(resource.data().length)
                .header(HttpHeaders.CACHE_CONTROL, AVATAR_CACHE_CONTROL)
                .header(HttpHeaders.ETAG, resource.etag())
                .header("X-Content-Type-Options", "nosniff")
                .body(resource.data());
    }

    private static boolean matchesEtag(String ifNoneMatchHeader, String currentEtag) {
        if (ifNoneMatchHeader == null || ifNoneMatchHeader.isBlank() || currentEtag == null) {
            return false;
        }
        String trimmed = ifNoneMatchHeader.trim();
        if ("*".equals(trimmed)) {
            return true;
        }
        for (String token : trimmed.split(",")) {
            String candidate = token.trim();
            if (candidate.startsWith("W/")) {
                candidate = candidate.substring(2).trim();
            }
            if (currentEtag.equals(candidate)) {
                return true;
            }
        }
        return false;
    }
}
