package com.skillmatch.user.service;

import com.skillmatch.user.exception.AvatarStorageException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "local", matchIfMissing = true)
public class LocalAvatarStorageService implements AvatarStorageService {

    private final AvatarImageProcessor imageProcessor;

    @Value("${app.avatar.storage-path}")
    private String storagePath;

    @Value("${app.avatar.max-file-size-mb:5}")
    private int maxFileSizeMb;

    @Override
    public String storeAvatar(UUID userId, MultipartFile file) {
        if (file == null) {
            log.warn("Avatar upload failed for user {}: MultipartFile is null", userId);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is missing");
        }
        if (file.isEmpty()) {
            log.warn("Avatar upload failed for user {}: File is empty", userId);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File must not be empty");
        }
        if (file.getSize() > (long) maxFileSizeMb * 1024 * 1024) {
            log.warn("Avatar upload failed for user {}: File size {} exceeds max {}MB", userId, file.getSize(), maxFileSizeMb);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File exceeds maximum allowed size");
        }
        String contentType = file.getContentType();
        if (contentType == null || (!contentType.startsWith("image/"))) {
            log.warn("Avatar upload failed for user {}: Invalid content type {}", userId, contentType);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only image files are supported");
        }

        try {
            byte[] imageBytes = imageProcessor.processAvatar(file);

            String fileId = UUID.randomUUID().toString();
            String storageKey = "users/" + userId + "/avatars/" + fileId + ".jpg";
            Path storageDir = Paths.get(storagePath);
            Path destination = storageDir.resolve(storageKey);
            
            Files.createDirectories(destination.getParent());
            Files.write(destination, imageBytes);

            return storageKey;

        } catch (IOException e) {
            log.error("Failed to store avatar for user {}", userId, e);
            throw new AvatarStorageException("Failed to store avatar image", e);
        }
    }

    @Override
    public void deleteAvatar(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) return;
        if (storageKey.startsWith("http")) return;
        
        Path filePath = Paths.get(storagePath).resolve(storageKey);
        try {
            Files.deleteIfExists(filePath);
        } catch (IOException e) {
            log.warn("Failed to delete avatar file {}", storageKey, e);
        }
    }

    @Override
    public Optional<byte[]> loadAvatar(String storageKey) {
        if (storageKey == null || storageKey.isBlank()) return Optional.empty();
        Path filePath = Paths.get(storagePath).resolve(storageKey);
        if (!Files.exists(filePath)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readAllBytes(filePath));
        } catch (IOException e) {
            log.error("Failed to read avatar file {}", storageKey, e);
            return Optional.empty();
        }
    }
}
