package com.smartstock.common.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class CloudinaryFileStorageServiceTest {

    private static final String CLOUD_NAME = "smartstock-demo";
    private static final String API_KEY = "test-api-key-12345";
    private static final String API_SECRET = "super-secret-cloudinary-value-999";
    private static final String FOLDER = "smartstock/receipts";
    private static final String UPLOAD_URL = "https://api.cloudinary.com/v1_1/" + CLOUD_NAME + "/image/upload";
    private static final String DESTROY_URL = "https://api.cloudinary.com/v1_1/" + CLOUD_NAME + "/image/destroy";

    private StorageProperties properties;
    private ObjectMapper objectMapper;
    private MockRestServiceServer mockServer;
    private CloudinaryFileStorageService storageService;

    @BeforeEach
    void setUp() {
        properties = new StorageProperties(
                "CLOUDINARY",
                "./uploads",
                new StorageProperties.Cloudinary(CLOUD_NAME, API_KEY, API_SECRET, FOLDER)
        );
        objectMapper = new ObjectMapper();
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        storageService = new CloudinaryFileStorageService(properties, builder.build(), objectMapper);
    }

    @Test
    void store_uploadsSignedImageAndReturnsStorageKey() {
        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x01, 0x02};
        String returnedPublicId = FOLDER + "/abc123";
        String returnedUrl = "https://res.cloudinary.com/" + CLOUD_NAME + "/image/upload/v1730000000/" + returnedPublicId + ".jpg";

        mockServer.expect(requestTo(UPLOAD_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    MockClientHttpRequest mockRequest = (MockClientHttpRequest) request;
                    String contentType = mockRequest.getHeaders().getFirst("Content-Type");
                    assertThat(contentType).startsWith(MediaType.MULTIPART_FORM_DATA_VALUE);

                    String body = mockRequest.getBodyAsString(StandardCharsets.UTF_8);
                    assertThat(body).doesNotContain(API_SECRET);
                    assertThat(body).contains("name=\"api_key\"");
                    assertThat(body).contains(API_KEY);
                    assertThat(body).contains("name=\"folder\"");
                    assertThat(body).contains(FOLDER);
                    assertThat(body).contains("name=\"timestamp\"");
                    assertThat(body).contains("name=\"signature\"");
                    assertThat(body).contains("name=\"public_id\"");
                    assertThat(body).contains("name=\"file\"");

                    String folder = extractMultipartValue(body, "folder");
                    String publicId = extractMultipartValue(body, "public_id");
                    String timestamp = extractMultipartValue(body, "timestamp");
                    String signature = extractMultipartValue(body, "signature");

                    assertThat(folder).isEqualTo(FOLDER);
                    assertThat(publicId).matches("^[0-9a-f\\-]{36}$");
                    assertThat(timestamp).matches("^\\d{10,}$");

                    String expectedSig = sha1Hex("folder=" + folder + "&public_id=" + publicId + "&timestamp=" + timestamp + API_SECRET);
                    assertThat(signature).isEqualTo(expectedSig);
                })
                .andRespond(withSuccess(
                        "{\"public_id\":\"" + returnedPublicId + "\",\"secure_url\":\"" + returnedUrl + "\"}",
                        MediaType.APPLICATION_JSON
                ));

        String storageKey = storageService.store(imageBytes, "jpg");

        assertThat(storageKey).isEqualTo("cloudinary:" + returnedPublicId + "|" + returnedUrl);
        mockServer.verify();
    }

    @Test
    void load_fetchesImageBytesFromValidatedCloudinaryHost_andBlocksSsrfUrl() {
        byte[] expectedBytes = new byte[]{0x10, 0x20, 0x30, 0x40};
        String validUrl = "https://res.cloudinary.com/" + CLOUD_NAME + "/image/upload/v1730000000/smartstock/receipts/item.png";
        String validStorageKey = "cloudinary:smartstock/receipts/item|" + validUrl;

        mockServer.expect(requestTo(validUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(expectedBytes, MediaType.IMAGE_PNG));

        byte[] loaded = storageService.load(validStorageKey);
        assertThat(loaded).isEqualTo(expectedBytes);
        mockServer.verify();

        // Reset mock server and verify NO outbound HTTP request is ever made for unsafe URLs
        mockServer.reset();

        assertThatThrownBy(() -> storageService.load("cloudinary:x|http://169.254.169.254/latest/meta-data/"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storageService.load("cloudinary:x|https://evil.com/" + CLOUD_NAME + "/image/upload/a.png"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storageService.load("cloudinary:x|https://res.cloudinary.com/other-cloud/image/upload/a.png"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storageService.load("cloudinary:x|http://res.cloudinary.com/" + CLOUD_NAME + "/image/upload/a.png"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storageService.load("cloudinary:x|https://res.cloudinary.com@evil.com/" + CLOUD_NAME + "/a.png"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storageService.load("cloudinary:x|https://res.cloudinary.com/" + CLOUD_NAME + "/../other-cloud/a.png"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        assertThatThrownBy(() -> storageService.load("http://169.254.169.254/latest/meta-data/"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        mockServer.verify();
    }

    @Test
    void load_throwsNotFoundWhenCloudinaryReturns404() {
        String validUrl = "https://res.cloudinary.com/" + CLOUD_NAME + "/image/upload/v1730000000/smartstock/receipts/missing.png";
        String validStorageKey = "cloudinary:smartstock/receipts/missing|" + validUrl;

        mockServer.expect(requestTo(validUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> storageService.load(validStorageKey))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);

        mockServer.verify();
    }

    @Test
    void deleteIfExists_callsSignedDestroyEndpoint() {
        String publicId = FOLDER + "/to-delete-1";
        String storageKey = "cloudinary:" + publicId
                + "|https://res.cloudinary.com/" + CLOUD_NAME + "/image/upload/v1/" + publicId + ".jpg";

        mockServer.expect(requestTo(DESTROY_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    MockClientHttpRequest mockRequest = (MockClientHttpRequest) request;
                    String contentType = mockRequest.getHeaders().getFirst("Content-Type");
                    assertThat(contentType).startsWith(MediaType.APPLICATION_FORM_URLENCODED_VALUE);

                    String body = mockRequest.getBodyAsString(StandardCharsets.UTF_8);
                    assertThat(body).doesNotContain(API_SECRET);

                    Map<String, String> params = parseFormUrlEncoded(body);
                    assertThat(params.get("public_id")).isEqualTo(publicId);
                    assertThat(params.get("api_key")).isEqualTo(API_KEY);
                    assertThat(params.get("timestamp")).matches("^\\d{10,}$");

                    String expectedSig = sha1Hex("public_id=" + publicId + "&timestamp=" + params.get("timestamp") + API_SECRET);
                    assertThat(params.get("signature")).isEqualTo(expectedSig);
                })
                .andRespond(withSuccess("{\"result\":\"ok\"}", MediaType.APPLICATION_JSON));

        storageService.deleteIfExists(storageKey);

        mockServer.verify();
    }

    @Test
    void constructor_failsFastWhenCredentialsMissingOrInvalid() {
        StorageProperties missingCloudName = new StorageProperties(
                "CLOUDINARY",
                "./uploads",
                new StorageProperties.Cloudinary("   ", API_KEY, API_SECRET, FOLDER)
        );
        StorageProperties missingApiKey = new StorageProperties(
                "CLOUDINARY",
                "./uploads",
                new StorageProperties.Cloudinary(CLOUD_NAME, "", API_SECRET, FOLDER)
        );
        StorageProperties missingApiSecret = new StorageProperties(
                "CLOUDINARY",
                "./uploads",
                new StorageProperties.Cloudinary(CLOUD_NAME, API_KEY, null, FOLDER)
        );
        StorageProperties invalidCloudName = new StorageProperties(
                "CLOUDINARY",
                "./uploads",
                new StorageProperties.Cloudinary("bad/cloud..name", API_KEY, API_SECRET, FOLDER)
        );

        RestClient client = RestClient.builder().build();
        assertThatThrownBy(() -> new CloudinaryFileStorageService(missingCloudName, client, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLOUDINARY_CLOUD_NAME");
        assertThatThrownBy(() -> new CloudinaryFileStorageService(missingApiKey, client, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLOUDINARY_API_KEY");
        assertThatThrownBy(() -> new CloudinaryFileStorageService(missingApiSecret, client, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLOUDINARY_API_SECRET");
        assertThatThrownBy(() -> new CloudinaryFileStorageService(invalidCloudName, client, objectMapper))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CLOUDINARY_CLOUD_NAME");
    }

    @Test
    void storeAndLoad_matchMixedCaseCloudNameCaseInsensitively() {
        String mixedCloudName = "MyShop";
        String lowerCloudName = "myshop";
        StorageProperties mixedProps = new StorageProperties(
                "CLOUDINARY",
                "./uploads",
                new StorageProperties.Cloudinary(mixedCloudName, API_KEY, API_SECRET, FOLDER)
        );
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        CloudinaryFileStorageService service = new CloudinaryFileStorageService(mixedProps, builder.build(), objectMapper);

        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        String returnedPublicId = FOLDER + "/mixed-case-1";
        String lowerDeliveryUrl = "https://res.cloudinary.com/" + lowerCloudName + "/image/upload/v1730000000/" + returnedPublicId + ".jpg";

        server.expect(requestTo("https://api.cloudinary.com/v1_1/" + mixedCloudName + "/image/upload"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"public_id\":\"" + returnedPublicId + "\",\"secure_url\":\"" + lowerDeliveryUrl + "\"}",
                        MediaType.APPLICATION_JSON
                ));
        server.expect(requestTo(lowerDeliveryUrl))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(imageBytes, MediaType.IMAGE_JPEG));

        String storageKey = service.store(imageBytes, "jpg");
        assertThat(storageKey).isEqualTo("cloudinary:" + returnedPublicId + "|" + lowerDeliveryUrl);
        assertThat(service.load(storageKey)).isEqualTo(imageBytes);
        server.verify();

        server.reset();
        assertThatThrownBy(() -> service.load("cloudinary:x|https://res.cloudinary.com/other-shop/image/upload/a.jpg"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);
        server.verify();
    }

    @Test
    void store_attemptsBestEffortDestroyWhenPostUploadSecureUrlInvalid() {
        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        String returnedPublicId = FOLDER + "/orphan-1";
        String invalidUrl = "https://evil.com/" + CLOUD_NAME + "/image/upload/" + returnedPublicId + ".jpg";

        mockServer.expect(requestTo(UPLOAD_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"public_id\":\"" + returnedPublicId + "\",\"secure_url\":\"" + invalidUrl + "\"}",
                        MediaType.APPLICATION_JSON
                ));
        mockServer.expect(requestTo(DESTROY_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(request -> {
                    MockClientHttpRequest mockRequest = (MockClientHttpRequest) request;
                    Map<String, String> params = parseFormUrlEncoded(mockRequest.getBodyAsString(StandardCharsets.UTF_8));
                    assertThat(params.get("public_id")).isEqualTo(returnedPublicId);
                    assertThat(params.get("api_key")).isEqualTo(API_KEY);
                })
                .andRespond(withSuccess("{\"result\":\"ok\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> storageService.store(imageBytes, "jpg"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        mockServer.verify();
    }

    @Test
    void store_preservesValidationErrorWhenOrphanCleanupFails() {
        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        String returnedPublicId = FOLDER + "/orphan-2";
        String invalidUrl = "https://evil.com/" + CLOUD_NAME + "/image/upload/" + returnedPublicId + ".jpg";

        mockServer.expect(requestTo(UPLOAD_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"public_id\":\"" + returnedPublicId + "\",\"secure_url\":\"" + invalidUrl + "\"}",
                        MediaType.APPLICATION_JSON
                ));
        mockServer.expect(requestTo(DESTROY_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> storageService.store(imageBytes, "jpg"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        mockServer.verify();
    }

    @Test
    void store_skipsOrphanCleanupWhenReturnedPublicIdIsUnsafe() {
        byte[] imageBytes = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        String unsafePublicId = "../escape/id";
        String invalidUrl = "https://evil.com/" + CLOUD_NAME + "/image/upload/bad.jpg";

        mockServer.expect(requestTo(UPLOAD_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"public_id\":\"" + unsafePublicId + "\",\"secure_url\":\"" + invalidUrl + "\"}",
                        MediaType.APPLICATION_JSON
                ));

        assertThatThrownBy(() -> storageService.store(imageBytes, "jpg"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_FILE_FORMAT);

        mockServer.verify();
    }

    @Test
    void storageProperties_toStringRedactsCloudinaryApiSecret() {
        String rendered = properties.toString();

        assertThat(rendered).doesNotContain(API_SECRET);
        assertThat(rendered).doesNotContain(API_KEY);
        assertThat(rendered).contains(CLOUD_NAME);
        assertThat(rendered).contains("apiSecret=***");
        assertThat(rendered).contains("apiKey=***");
    }

    private static String extractMultipartValue(String body, String fieldName) {
        Pattern pattern = Pattern.compile(
                "name=\"" + Pattern.quote(fieldName) + "\"(?:\\r?\\n[^\\r\\n]+)*\\r?\\n\\r?\\n([^\\r\\n]+)"
        );
        Matcher matcher = pattern.matcher(body);
        assertThat(matcher.find()).as("Expected multipart field '%s' in body", fieldName).isTrue();
        return matcher.group(1).trim();
    }

    private static Map<String, String> parseFormUrlEncoded(String body) {
        return Arrays.stream(body.split("&"))
                .map(pair -> pair.split("=", 2))
                .collect(Collectors.toMap(
                        kv -> URLDecoder.decode(kv[0], StandardCharsets.UTF_8),
                        kv -> kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : ""
                ));
    }

    private static String sha1Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
