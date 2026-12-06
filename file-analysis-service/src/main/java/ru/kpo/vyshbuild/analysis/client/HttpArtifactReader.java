package ru.kpo.vyshbuild.analysis.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import ru.kpo.vyshbuild.analysis.application.ArtifactReader;

import java.util.UUID;

@Component
public class HttpArtifactReader implements ArtifactReader {
    private final RestClient client;

    public HttpArtifactReader(
            @Value("${vyshbuild.storing.base-url}") String baseUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(5000);

        client = RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(factory)
            .build();
    }

    @Override
    public Artifact read(UUID artifactId) {
        try {
            var response = client.get()
                .uri("/internal/artifacts/{artifactId}", artifactId)
                .retrieve()
                .toEntity(byte[].class);

            String fileName = response.getHeaders()
                .getContentDisposition().getFilename();

            if (fileName == null || fileName.isBlank()) {
                throw new ReadException(
                    Failure.INVALID_RESPONSE,
                    "Storing Service did not return a file name", null
                );
            }

            byte[] content = response.getBody();

            return new Artifact(
                fileName, content == null ? new byte[0] : content
            );
        } catch (ResourceAccessException exception) {
            throw new ReadException(
                Failure.UNAVAILABLE, "Storing Service is unavailable", exception
            );
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();

            if (status == 404) {
                throw new ReadException(
                    Failure.NOT_FOUND, "Artifact not found", exception
                );
            }

            if (status == 503 || status == 504) {
                throw new ReadException(
                    Failure.UNAVAILABLE, "Storing Service is unavailable", exception
                );
            }

            throw new ReadException(
                Failure.INVALID_RESPONSE,
                "Storing Service returned HTTP " + status, exception
            );
        } catch (RestClientException | IllegalArgumentException exception) {
            throw new ReadException(
                Failure.INVALID_RESPONSE,
                "Invalid response from Storing Service", exception
            );
        }
    }
}
