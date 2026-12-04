package com.cinema.payment;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.cinema.payment.config.SecurityConfiguration;
import com.cinema.payment.controller.AdminPaymentController;
import com.cinema.payment.entity.PaymentEntity;
import com.cinema.payment.exception.ApiExceptionHandler;
import com.cinema.payment.repository.PaymentRepository;
import com.cinema.payment.service.PaymentService;

class AdminPaymentSecurityTests {
    private static final String PATH = "/api/v1/admin/payments/by-booking/{bookingId}";
    private final UUID bookingId = UUID.randomUUID();
    private final AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
    private MockMvc mvc;
    private PaymentRepository repository;

    @BeforeEach
    void setUp() {
        context.setServletContext(new MockServletContext());
        context.register(TestConfiguration.class);
        context.refresh();
        repository = context.getBean(PaymentRepository.class);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean(FilterChainProxy.class)).build();
    }

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void rejectsAnonymousCustomersAndManagersBeforeReadingPaymentData() throws Exception {
        mvc.perform(get(PATH, bookingId)).andExpect(status().isUnauthorized());
        for (String role : List.of("CUSTOMER", "CINEMA_MANAGER")) {
            mvc.perform(get(PATH, bookingId).header("Authorization", "Bearer " + role))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(repository);
    }

    @Test
    void adminGetsOnlyTheOwnedPaymentSummaryAndMissingPaymentIsNotFound() throws Exception {
        UUID paymentId = UUID.randomUUID();
        PaymentEntity payment = new PaymentEntity();
        payment.setId(paymentId);
        payment.setBookingId(bookingId);
        payment.setUserId(UUID.randomUUID());
        payment.setStatus("PROVIDER_PENDING");
        payment.setAmountMinor(95000L);
        payment.setCurrency("VND");
        payment.setCreatedAt(Instant.parse("2026-01-01T10:00:00Z"));
        payment.setUpdatedAt(Instant.parse("2026-01-01T10:01:00Z"));
        when(repository.findByBookingId(bookingId)).thenReturn(Optional.of(payment));

        mvc.perform(get(PATH, bookingId).header("Authorization", "Bearer ADMIN"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.paymentId").value(paymentId.toString()))
                .andExpect(jsonPath("$.bookingId").value(bookingId.toString()))
                .andExpect(jsonPath("$.status").value("PROVIDER_PENDING"))
                .andExpect(jsonPath("$.amountMinor").value(95000))
                .andExpect(jsonPath("$.currency").value("VND"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andExpect(jsonPath("$.length()").value(7));
        mvc.perform(get(PATH, UUID.randomUUID()).header("Authorization", "Bearer ADMIN"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfiguration.class, AdminPaymentController.class, ApiExceptionHandler.class})
    static class TestConfiguration {
        @Bean
        PaymentRepository paymentRepository() {
            return mock(PaymentRepository.class);
        }

        @Bean
        PaymentService paymentService(PaymentRepository payments) {
            return new PaymentService(payments, null, null, null, null);
        }

        @Bean
        JwtDecoder jwtDecoder() {
            return token -> Jwt.withTokenValue(token).header("alg", "HS256").subject(UUID.randomUUID().toString())
                    .claim("roles", List.of(token))
                    .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        }
    }
}
