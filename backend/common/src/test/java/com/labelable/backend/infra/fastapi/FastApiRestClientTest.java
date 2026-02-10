package com.labelable.backend.infra.fastapi;

import com.labelable.backend.dto.fastapi.DocumentUploadResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FastApiRestClientTest {

    @Test
    void uploadDocumentsSendsMultipartAndMapsResponse() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder)
                .ignoreExpectOrder(true)
                .build();
        FastApiRestClient client = new FastApiRestClient(builder.build());

        List<MultipartFile> files = List.of(
                new MockMultipartFile("files", "doc1.pdf", "application/pdf", "pdf-data".getBytes(StandardCharsets.UTF_8)),
                new MockMultipartFile("files", "doc2.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8))
        );

        String responseBody = """
                {"country_code":"US","uploaded":["doc1.pdf"],"failed":["doc2.txt"],"message":"partial"}
                """;

        server.expect(ExpectedCount.once(), requestTo("http://localhost/api/v1/documents/US"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(request -> {
                    MockClientHttpRequest mockRequest = (MockClientHttpRequest) request;
                    String body = mockRequest.getBodyAsString(StandardCharsets.UTF_8);
                    assertTrue(body.contains("filename=\"doc1.pdf\""));
                    assertTrue(body.contains("filename=\"doc2.txt\""));
                    assertTrue(body.contains("Content-Type: application/pdf"));
                    assertTrue(body.contains("Content-Type: text/plain"));
                })
                .andRespond(withSuccess(responseBody, MediaType.APPLICATION_JSON));

        DocumentUploadResponse response = client.uploadDocuments("US", files);

        assertEquals("US", response.countryCode());
        assertEquals(List.of("doc1.pdf"), response.uploaded());
        assertEquals(List.of("doc2.txt"), response.failed());
        server.verify();
    }
}
