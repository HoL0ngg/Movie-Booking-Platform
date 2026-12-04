package com.cinema.booking.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.cinema.booking.exception.ApiException;
import com.cinema.booking.filter.TraceIdFilter;

@Component
public class CinemaAssignmentClient {
    private final RestClient client;

    public CinemaAssignmentClient(@Value("${cinema.catalog.base-url}") String baseUrl) {
        var httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    public UUID requireAssignedCinema(Jwt jwt) {
        try {
            var cinema = client.get().uri("/api/v1/manager/cinema")
                    .headers(headers -> {
                        headers.setBearerAuth(jwt.getTokenValue());
                        String traceId = MDC.get(TraceIdFilter.TRACE_ID_ATTRIBUTE);
                        if (traceId != null) {
                            headers.set(TraceIdFilter.TRACE_ID_HEADER, traceId);
                        }
                    })
                    .retrieve()
                    .body(AssignedCinema.class);
            if (cinema != null && cinema.id() != null) {
                return cinema.id();
            }
        } catch (RestClientResponseException failure) {
            if (failure.getStatusCode() == HttpStatus.FORBIDDEN
                    || failure.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Tài khoản chưa được phân công rạp");
            }
            throw assignmentUnavailable();
        } catch (RestClientException failure) {
            throw assignmentUnavailable();
        }
        throw assignmentUnavailable();
    }

    private ApiException assignmentUnavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kiểm tra rạp được phân công");
    }

    private record AssignedCinema(UUID id) {
    }
}
