package com.apartmentledger.operations.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import software.amazon.awssdk.core.sync.RequestBody;
import java.time.Duration;

import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class S3StorageService {

    private final Optional<S3Presigner> s3Presigner;
    private final Optional<S3Client> s3Client;

    @Value("${app.aws.s3.bucket-name}")
    private String bucketName;

    public String generateUploadPresignedUrl(String key, String contentType) {
        if (s3Presigner.isEmpty()) {
            log.warn("AWS S3 is disabled. Returning mock upload URL for key: {}", key);
            return "http://localhost:8080/mock-s3-upload/" + key;
        }

        PutObjectRequest objectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType)
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(15))
                .putObjectRequest(objectRequest)
                .build();

        return s3Presigner.get().presignPutObject(presignRequest).url().toString();
    }

    public String generateDownloadPresignedUrl(String key) {
        if (s3Presigner.isEmpty()) {
            log.warn("AWS S3 is disabled. Returning mock download URL for key: {}", key);
            return "http://localhost:8080/mock-s3-download/" + key;
        }

        GetObjectRequest objectRequest = GetObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .build();

        GetObjectPresignRequest presignRequest = GetObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(15))
                .getObjectRequest(objectRequest)
                .build();

        return s3Presigner.get().presignGetObject(presignRequest).url().toString();
    }

    public void uploadFile(String key, byte[] content, String contentType) {
        if (s3Client.isEmpty()) {
            log.warn("AWS S3 is disabled. Skipping file upload for key: {}", key);
            return;
        }

        PutObjectRequest objectRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(key)
                .contentType(contentType)
                .build();
        s3Client.get().putObject(objectRequest, RequestBody.fromBytes(content));
    }
}
