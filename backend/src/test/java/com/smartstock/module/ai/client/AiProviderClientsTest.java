package com.smartstock.module.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartstock.common.exception.BusinessException;
import com.smartstock.common.exception.ErrorCode;
import com.smartstock.module.ai.dto.ExtractedInvoiceSchema;
import com.smartstock.module.ai.dto.LowStockAiInput;
import com.smartstock.module.ai.dto.LowStockAiOutputSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AiProviderClientsTest {

    private static final String GEMINI_BASE = "https://generativelanguage.googleapis.com";
    private static final String GEMINI_URL = GEMINI_BASE + "/v1beta/models/gemini-2.5-flash:generateContent";
    private static final String OPENROUTER_BASE = "https://openrouter.ai/api/v1";
    private static final String OPENROUTER_URL = OPENROUTER_BASE + "/chat/completions";

    private static final String VALID_INVOICE_JSON = """
            {
              "isValidInvoice": true,
              "rejectionReason": null,
              "overallConfidence": 0.94,
              "supplier": {
                "name": "Cong ty TNHH ABC",
                "phone": "0901234567",
                "taxCode": "0312345678",
                "address": "123 Le Loi, Q1"
              },
              "invoiceNumber": "HD-001",
              "invoiceDate": "2026-12-20",
              "currency": "VND",
              "grandTotal": 300001.00,
              "items": [
                {
                  "rawSku": "COCA-330ML",
                  "rawName": "Nuoc ngot Coca Cola lon 330ml",
                  "unit": "lon",
                  "quantity": 2,
                  "unitPrice": 150000.50,
                  "lineTotal": 300001.00,
                  "confidence": 0.96,
                  "note": null
                }
              ]
            }
            """;

    private static final String VALID_ALERT_JSON = """
            {
              "executiveSummary": "Co 1 mat hang can nhap gap trong 48 gio toi.",
              "alerts": [
                {
                  "productId": 12,
                  "urgencyLevel": "CRITICAL",
                  "reasonCode": "SALES_SPIKE",
                  "explanation": "Ton kho chi con 18 chai, toc do ban 7 ngay la 12.0 chai/ngay tang 84.05% so voi 23 ngay truoc, du kien het trong 1.7 ngay.",
                  "suggestedReorderQty": 140,
                  "actionAdvice": "Can tao phieu nhap ngay trong hom nay de tranh dut hang."
                }
              ]
            }
            """;

    private ObjectMapper objectMapper;
    private AiPromptLoader promptLoader;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
        promptLoader = new AiPromptLoader(objectMapper);
    }

    @Test
    void geminiSchemaAdapter_convertsVisionAndAlertSchemasCleanlyWithoutMutation() {
        JsonNode rawVision = promptLoader.getReceiptVisionSchema();
        JsonNode adaptedVision = GeminiSchemaAdapter.toGeminiSchema(rawVision);

        assertNoAdditionalProperties(adaptedVision);
        assertThat(rawVision.has("additionalProperties")).isTrue();
        assertThat(adaptedVision.path("type").asText()).isEqualTo("OBJECT");
        assertThat(adaptedVision.path("required")).hasSize(9);

        JsonNode rejectionReason = adaptedVision.path("properties").path("rejectionReason");
        assertThat(rejectionReason.path("type").asText()).isEqualTo("STRING");
        assertThat(rejectionReason.path("nullable").asBoolean()).isTrue();

        JsonNode grandTotal = adaptedVision.path("properties").path("grandTotal");
        assertThat(grandTotal.path("type").asText()).isEqualTo("NUMBER");
        assertThat(grandTotal.path("nullable").asBoolean()).isTrue();

        JsonNode currency = adaptedVision.path("properties").path("currency");
        assertThat(currency.path("type").asText()).isEqualTo("STRING");
        assertThat(currency.path("enum")).hasSize(2);

        JsonNode supplierName = adaptedVision.path("properties").path("supplier").path("properties").path("name");
        assertThat(supplierName.path("type").asText()).isEqualTo("STRING");
        assertThat(supplierName.path("nullable").asBoolean()).isTrue();

        JsonNode itemProps = adaptedVision.path("properties").path("items").path("items").path("properties");
        assertThat(itemProps.path("quantity").path("type").asText()).isEqualTo("INTEGER");
        assertThat(itemProps.path("rawSku").path("type").asText()).isEqualTo("STRING");
        assertThat(itemProps.path("rawSku").path("nullable").asBoolean()).isTrue();

        JsonNode rawAlert = promptLoader.getLowStockAlertSchema();
        JsonNode adaptedAlert = GeminiSchemaAdapter.toGeminiSchema(rawAlert);

        assertNoAdditionalProperties(adaptedAlert);
        assertThat(adaptedAlert.path("type").asText()).isEqualTo("OBJECT");
        assertThat(adaptedAlert.path("required")).hasSize(2);
        JsonNode alertItemProps = adaptedAlert.path("properties").path("alerts").path("items").path("properties");
        assertThat(alertItemProps.path("urgencyLevel").path("enum")).hasSize(3);
        assertThat(alertItemProps.path("reasonCode").path("enum")).hasSize(5);
        assertThat(adaptedAlert.path("properties").path("alerts").path("items").path("required")).hasSize(6);
    }

    @Test
    void geminiAiClient_extractInvoiceFromImage_sendsStructuredOutputAndKeyHeaderAndParsesBigDecimals() throws Exception {
        AiProperties props = geminiProps("test-gemini-key", 1);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        GeminiAiClient client = new GeminiAiClient(props, promptLoader, objectMapper, restClient, restClient);

        byte[] imageBytes = "fake-jpeg-data".getBytes(StandardCharsets.UTF_8);
        String expectedBase64 = Base64.getEncoder().encodeToString(imageBytes);
        String geminiResponse = wrapGeminiResponse(VALID_INVOICE_JSON, 512, 128);

        server.expect(requestTo(GEMINI_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-gemini-key"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(request -> {
                    JsonNode body = objectMapper.readTree(request.getBody().toString());
                    assertThat(request.getURI().getQuery()).isNull();
                    assertThat(body.path("generationConfig").path("responseMimeType").asText())
                            .isEqualTo("application/json");
                    assertThat(body.path("generationConfig").path("temperature").decimalValue())
                            .isEqualByComparingTo("0.1");
                    assertThat(body.path("generationConfig").path("responseSchema").isObject()).isTrue();
                    assertNoAdditionalProperties(body.path("generationConfig").path("responseSchema"));

                    JsonNode inlineData = body.path("contents").get(0).path("parts").get(1).path("inlineData");
                    assertThat(inlineData.path("mimeType").asText()).isEqualTo("image/jpeg");
                    assertThat(inlineData.path("data").asText()).isEqualTo(expectedBase64);
                })
                .andRespond(withSuccess(geminiResponse, MediaType.APPLICATION_JSON));

        AiCallResult<ExtractedInvoiceSchema> result = client.extractInvoiceFromImage(
                imageBytes, "image/jpeg", "Hoa don nhap nuoc ngot"
        );

        server.verify();
        assertThat(result.providerName()).isEqualTo("GEMINI");
        assertThat(result.modelName()).isEqualTo("gemini-2.5-flash");
        assertThat(result.promptTokens()).isEqualTo(512);
        assertThat(result.completionTokens()).isEqualTo(128);
        assertThat(result.latencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(result.rawResponse()).contains("Nuoc ngot Coca Cola lon 330ml");
        assertThat(result.parsed().isValidInvoice()).isTrue();
        assertThat(result.parsed().grandTotal()).isEqualByComparingTo(new BigDecimal("300001.00"));
        assertThat(result.parsed().items()).hasSize(1);
        assertThat(result.parsed().items().getFirst().unitPrice()).isEqualByComparingTo(new BigDecimal("150000.50"));
    }

    @Test
    void geminiAiClient_retriesOnceOn503And429AndSucceeds() throws Exception {
        AiProperties props = geminiProps("test-gemini-key", 1);
        String geminiResponse = wrapGeminiResponse(VALID_INVOICE_JSON, 100, 50);

        for (HttpStatus transientStatus : List.of(HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.TOO_MANY_REQUESTS)) {
            RestClient.Builder builder = RestClient.builder();
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            RestClient restClient = builder.build();
            GeminiAiClient client = new GeminiAiClient(props, promptLoader, objectMapper, restClient, restClient);

            server.expect(requestTo(GEMINI_URL))
                    .andRespond(withStatus(transientStatus));
            server.expect(requestTo(GEMINI_URL))
                    .andRespond(withSuccess(geminiResponse, MediaType.APPLICATION_JSON));

            AiCallResult<ExtractedInvoiceSchema> result = client.extractInvoiceFromImage(
                    new byte[]{1, 2, 3}, "image/jpeg", null
            );

            server.verify();
            assertThat(result.parsed().isValidInvoice()).isTrue();
        }
    }

    @Test
    void geminiAiClient_throwsAiProviderErrorOnDouble500Or400WithoutRetry() {
        AiProperties props = geminiProps("test-gemini-key", 1);

        RestClient.Builder builder500 = RestClient.builder();
        MockRestServiceServer server500 = MockRestServiceServer.bindTo(builder500).build();
        RestClient client500 = builder500.build();
        GeminiAiClient gemini500 = new GeminiAiClient(props, promptLoader, objectMapper, client500, client500);

        server500.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        server500.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> gemini500.extractInvoiceFromImage(new byte[]{1}, "image/jpeg", null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);
        server500.verify();

        RestClient.Builder builder400 = RestClient.builder();
        MockRestServiceServer server400 = MockRestServiceServer.bindTo(builder400).build();
        RestClient client400 = builder400.build();
        GeminiAiClient gemini400 = new GeminiAiClient(props, promptLoader, objectMapper, client400, client400);

        server400.expect(requestTo(GEMINI_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> gemini400.extractInvoiceFromImage(new byte[]{1}, "image/jpeg", null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);
        server400.verify();
    }

    @Test
    void geminiAiClient_throwsAiProviderErrorOnMalformedJsonValidationFailureAndMissingApiKey() throws Exception {
        AiProperties props = geminiProps("test-gemini-key", 1);

        // Malformed JSON
        RestClient.Builder malformedBuilder = RestClient.builder();
        MockRestServiceServer malformedServer = MockRestServiceServer.bindTo(malformedBuilder).build();
        RestClient malformedRest = malformedBuilder.build();
        GeminiAiClient malformedClient = new GeminiAiClient(props, promptLoader, objectMapper, malformedRest, malformedRest);
        malformedServer.expect(requestTo(GEMINI_URL))
                .andRespond(withSuccess(wrapGeminiResponse("{not-valid-json", 10, 5), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> malformedClient.extractInvoiceFromImage(new byte[]{1}, "image/jpeg", null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);

        // Bean Validation failure (quantity = 0)
        String invalidQuantityJson = VALID_INVOICE_JSON.replace("\"quantity\": 2", "\"quantity\": 0");
        RestClient.Builder invalidBuilder = RestClient.builder();
        MockRestServiceServer invalidServer = MockRestServiceServer.bindTo(invalidBuilder).build();
        RestClient invalidRest = invalidBuilder.build();
        GeminiAiClient invalidClient = new GeminiAiClient(props, promptLoader, objectMapper, invalidRest, invalidRest);
        invalidServer.expect(requestTo(GEMINI_URL))
                .andRespond(withSuccess(wrapGeminiResponse(invalidQuantityJson, 10, 5), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> invalidClient.extractInvoiceFromImage(new byte[]{1}, "image/jpeg", null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);

        // Missing API key
        AiProperties missingKeyProps = geminiProps("   ", 1);
        RestClient unusedRest = RestClient.builder().build();
        GeminiAiClient missingKeyClient = new GeminiAiClient(missingKeyProps, promptLoader, objectMapper, unusedRest, unusedRest);

        assertThatThrownBy(() -> missingKeyClient.extractInvoiceFromImage(new byte[]{1}, "image/jpeg", null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);
    }

    @Test
    void geminiAiClient_throwsAiProviderErrorOnNullJsonLiteral() throws Exception {
        AiProperties props = geminiProps("test-gemini-key", 1);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        GeminiAiClient client = new GeminiAiClient(props, promptLoader, objectMapper, restClient, restClient);

        server.expect(requestTo(GEMINI_URL))
                .andRespond(withSuccess(wrapGeminiResponse("null", 10, 1), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.extractInvoiceFromImage(new byte[]{1}, "image/jpeg", null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);
        server.verify();
    }

    @Test
    void geminiAiClient_rejectsNullElementsInItemsAndAlertsLists() throws Exception {
        AiProperties props = geminiProps("test-gemini-key", 1);

        RestClient.Builder visionBuilder = RestClient.builder();
        MockRestServiceServer visionServer = MockRestServiceServer.bindTo(visionBuilder).build();
        RestClient visionRest = visionBuilder.build();
        GeminiAiClient visionClient = new GeminiAiClient(props, promptLoader, objectMapper, visionRest, visionRest);

        String nullItemJson = """
                {
                  "isValidInvoice": true,
                  "rejectionReason": null,
                  "overallConfidence": 0.9,
                  "supplier": {"name": "ABC", "phone": null, "taxCode": null, "address": null},
                  "invoiceNumber": "HD-1",
                  "invoiceDate": "2026-12-20",
                  "currency": "VND",
                  "grandTotal": 0,
                  "items": [null]
                }
                """;
        visionServer.expect(requestTo(GEMINI_URL))
                .andRespond(withSuccess(wrapGeminiResponse(nullItemJson, 10, 5), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> visionClient.extractInvoiceFromImage(new byte[]{1}, "image/jpeg", null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);
        visionServer.verify();

        RestClient.Builder alertBuilder = RestClient.builder();
        MockRestServiceServer alertServer = MockRestServiceServer.bindTo(alertBuilder).build();
        RestClient alertRest = alertBuilder.build();
        GeminiAiClient alertClient = new GeminiAiClient(props, promptLoader, objectMapper, alertRest, alertRest);

        String nullAlertJson = """
                {
                  "executiveSummary": "Tom tat ngan gon hop le.",
                  "alerts": [null]
                }
                """;
        alertServer.expect(requestTo(GEMINI_URL))
                .andRespond(withSuccess(wrapGeminiResponse(nullAlertJson, 10, 5), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> alertClient.analyzeLowStock(sampleLowStockInput()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);
        alertServer.verify();
    }

    @Test
    void geminiAiClient_analyzeLowStock_usesTemperature02AndParsesOutput() throws Exception {
        AiProperties props = geminiProps("test-gemini-key", 1);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        GeminiAiClient client = new GeminiAiClient(props, promptLoader, objectMapper, restClient, restClient);

        server.expect(requestTo(GEMINI_URL))
                .andExpect(header("x-goog-api-key", "test-gemini-key"))
                .andExpect(request -> {
                    JsonNode body = objectMapper.readTree(request.getBody().toString());
                    assertThat(body.path("generationConfig").path("responseMimeType").asText())
                            .isEqualTo("application/json");
                    assertThat(body.path("generationConfig").path("temperature").decimalValue())
                            .isEqualByComparingTo("0.2");
                    assertThat(body.path("generationConfig").path("responseSchema").isObject()).isTrue();
                    assertNoAdditionalProperties(body.path("generationConfig").path("responseSchema"));
                })
                .andRespond(withSuccess(wrapGeminiResponse(VALID_ALERT_JSON, 320, 140), MediaType.APPLICATION_JSON));

        AiCallResult<LowStockAiOutputSchema> result = client.analyzeLowStock(sampleLowStockInput());

        server.verify();
        assertThat(result.providerName()).isEqualTo("GEMINI");
        assertThat(result.parsed().executiveSummary()).contains("1 mat hang");
        assertThat(result.parsed().alerts()).hasSize(1);
        assertThat(result.parsed().alerts().getFirst().productId()).isEqualTo(12L);
        assertThat(result.parsed().alerts().getFirst().suggestedReorderQty()).isEqualTo(140);
    }

    @Test
    void openRouterAiClient_sendsStrictJsonSchemaAndBearerTokenForVisionAndAlert() throws Exception {
        AiProperties props = openRouterProps("test-openrouter-key", 1);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();
        OpenRouterAiClient client = new OpenRouterAiClient(props, promptLoader, objectMapper, restClient, restClient);

        byte[] imageBytes = "png-binary".getBytes(StandardCharsets.UTF_8);
        String expectedDataUrl = "data:image/png;base64," + Base64.getEncoder().encodeToString(imageBytes);

        // Vision call
        server.expect(requestTo(OPENROUTER_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-openrouter-key"))
                .andExpect(request -> {
                    JsonNode body = objectMapper.readTree(request.getBody().toString());
                    assertThat(body.path("model").asText()).isEqualTo("google/gemini-2.5-flash");
                    assertThat(body.path("temperature").decimalValue()).isEqualByComparingTo("0.1");
                    JsonNode responseFormat = body.path("response_format");
                    assertThat(responseFormat.path("type").asText()).isEqualTo("json_schema");
                    assertThat(responseFormat.path("json_schema").path("strict").asBoolean()).isTrue();
                    assertThat(responseFormat.path("json_schema").path("schema").path("additionalProperties").asBoolean())
                            .isFalse();
                    String url = body.path("messages").get(1).path("content").get(1).path("image_url").path("url").asText();
                    assertThat(url).isEqualTo(expectedDataUrl);
                })
                .andRespond(withSuccess(wrapOpenRouterResponse(VALID_INVOICE_JSON, 400, 110), MediaType.APPLICATION_JSON));

        AiCallResult<ExtractedInvoiceSchema> visionResult = client.extractInvoiceFromImage(
                imageBytes, "image/png", "note"
        );
        server.verify();
        assertThat(visionResult.providerName()).isEqualTo("OPENROUTER");
        assertThat(visionResult.promptTokens()).isEqualTo(400);
        assertThat(visionResult.completionTokens()).isEqualTo(110);
        assertThat(visionResult.parsed().grandTotal()).isEqualByComparingTo(new BigDecimal("300001.00"));

        // Alert call
        server.reset();
        server.expect(requestTo(OPENROUTER_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-openrouter-key"))
                .andExpect(request -> {
                    JsonNode body = objectMapper.readTree(request.getBody().toString());
                    assertThat(body.path("temperature").decimalValue()).isEqualByComparingTo("0.2");
                    JsonNode responseFormat = body.path("response_format");
                    assertThat(responseFormat.path("type").asText()).isEqualTo("json_schema");
                    assertThat(responseFormat.path("json_schema").path("strict").asBoolean()).isTrue();
                })
                .andRespond(withSuccess(wrapOpenRouterResponse(VALID_ALERT_JSON, 210, 95), MediaType.APPLICATION_JSON));

        AiCallResult<LowStockAiOutputSchema> alertResult = client.analyzeLowStock(sampleLowStockInput());
        server.verify();
        assertThat(alertResult.providerName()).isEqualTo("OPENROUTER");
        assertThat(alertResult.parsed().alerts()).hasSize(1);
        assertThat(alertResult.parsed().alerts().getFirst().reasonCode()).isEqualTo("SALES_SPIKE");
    }

    @Test
    void routingAiProviderClient_delegatesBasedOnConfiguredProviderAndRejectsUnknown() {
        GeminiAiClient gemini = mock(GeminiAiClient.class);
        OpenRouterAiClient openRouter = mock(OpenRouterAiClient.class);
        LowStockAiInput input = sampleLowStockInput();

        AiCallResult<LowStockAiOutputSchema> geminiRes = new AiCallResult<>(
                new LowStockAiOutputSchema("Summary", List.of()), "{}", "GEMINI", "gemini-2.5-flash", 1, 1, 5
        );
        AiCallResult<LowStockAiOutputSchema> orRes = new AiCallResult<>(
                new LowStockAiOutputSchema("Summary", List.of()), "{}", "OPENROUTER", "google/gemini-2.5-flash", 1, 1, 5
        );
        when(gemini.analyzeLowStock(input)).thenReturn(geminiRes);
        when(openRouter.analyzeLowStock(input)).thenReturn(orRes);

        RoutingAiProviderClient routeGemini = new RoutingAiProviderClient(geminiProps("k", 1), gemini, openRouter);
        assertThat(routeGemini.analyzeLowStock(input).providerName()).isEqualTo("GEMINI");
        verify(gemini).analyzeLowStock(input);

        RoutingAiProviderClient routeOpenRouter = new RoutingAiProviderClient(openRouterProps("k", 1), gemini, openRouter);
        assertThat(routeOpenRouter.analyzeLowStock(input).providerName()).isEqualTo("OPENROUTER");
        verify(openRouter).analyzeLowStock(input);

        AiProperties unknownProps = new AiProperties(
                "UNKNOWN_AI", 45, 30, 1, 0L,
                new AiProperties.GeminiProperties("k", GEMINI_BASE, "gemini-2.5-flash"),
                new AiProperties.OpenRouterProperties("k", OPENROUTER_BASE, "google/gemini-2.5-flash")
        );
        RoutingAiProviderClient routeUnknown = new RoutingAiProviderClient(unknownProps, gemini, openRouter);
        assertThatThrownBy(() -> routeUnknown.analyzeLowStock(input))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_ERROR);
    }

    @Test
    void aiProperties_toStringRedactsApiKeys() {
        AiProperties props = new AiProperties(
                "GEMINI", 45, 30, 1, 0L,
                new AiProperties.GeminiProperties("super-secret-gemini-key", GEMINI_BASE, "gemini-2.5-flash"),
                new AiProperties.OpenRouterProperties("super-secret-or-key", OPENROUTER_BASE, "google/gemini-2.5-flash")
        );

        assertThat(props.toString()).doesNotContain("super-secret-gemini-key");
        assertThat(props.toString()).doesNotContain("super-secret-or-key");
    }

    private AiProperties geminiProps(String apiKey, int maxRetries) {
        return new AiProperties(
                "GEMINI", 45, 30, maxRetries, 0L,
                new AiProperties.GeminiProperties(apiKey, GEMINI_BASE, "gemini-2.5-flash"),
                new AiProperties.OpenRouterProperties("", OPENROUTER_BASE, "google/gemini-2.5-flash")
        );
    }

    private AiProperties openRouterProps(String apiKey, int maxRetries) {
        return new AiProperties(
                "OPENROUTER", 45, 30, maxRetries, 0L,
                new AiProperties.GeminiProperties("", GEMINI_BASE, "gemini-2.5-flash"),
                new AiProperties.OpenRouterProperties(apiKey, OPENROUTER_BASE, "google/gemini-2.5-flash")
        );
    }

    private LowStockAiInput sampleLowStockInput() {
        return new LowStockAiInput(
                LocalDate.of(2026, 12, 9),
                14,
                List.of(new LowStockAiInput.LowStockProductMetrics(
                        12L,
                        "AQUA-500ML",
                        "Nuoc suoi Aquafina 500ml",
                        "chai",
                        18,
                        30,
                        84,
                        234,
                        new BigDecimal("12.0"),
                        new BigDecimal("6.52"),
                        new BigDecimal("7.8"),
                        new BigDecimal("84.05"),
                        new BigDecimal("10.74"),
                        new BigDecimal("1.7"),
                        133
                ))
        );
    }

    private String wrapGeminiResponse(String textJson, int promptTokens, int completionTokens) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "candidates", List.of(Map.of(
                        "content", Map.of(
                                "role", "model",
                                "parts", List.of(Map.of("text", textJson))
                        )
                )),
                "usageMetadata", Map.of(
                        "promptTokenCount", promptTokens,
                        "candidatesTokenCount", completionTokens
                )
        ));
    }

    private String wrapOpenRouterResponse(String contentJson, int promptTokens, int completionTokens) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "model", "google/gemini-2.5-flash",
                "choices", List.of(Map.of(
                        "message", Map.of(
                                "role", "assistant",
                                "content", contentJson
                        )
                )),
                "usage", Map.of(
                        "prompt_tokens", promptTokens,
                        "completion_tokens", completionTokens
                )
        ));
    }

    private void assertNoAdditionalProperties(JsonNode node) {
        if (node.isObject()) {
            assertThat(node.has("additionalProperties"))
                    .as("Gemini schema must not contain additionalProperties: %s", node)
                    .isFalse();
            Iterator<JsonNode> elements = node.elements();
            while (elements.hasNext()) {
                assertNoAdditionalProperties(elements.next());
            }
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                assertNoAdditionalProperties(item);
            }
        }
    }
}
