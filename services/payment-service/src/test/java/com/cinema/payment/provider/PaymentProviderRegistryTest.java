package com.cinema.payment.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import com.cinema.payment.exception.ApiException;
import org.junit.jupiter.api.Test;

class PaymentProviderRegistryTest {

    @Test
    void returnsProviderById() {
        PaymentProvider vnpay = provider("vnpay");
        PaymentProviderRegistry registry = new PaymentProviderRegistry(List.of(vnpay), "vnpay");

        assertThat(registry.resolve("VNPAY")).isSameAs(vnpay);
        assertThat(registry.resolve(null)).isSameAs(vnpay);
    }

    @Test
    void rejectsUnconfiguredProvider() {
        PaymentProviderRegistry registry = new PaymentProviderRegistry(List.of(provider("vnpay")), "vnpay");

        assertThatThrownBy(() -> registry.resolve("momo"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("momo");
    }

    @Test
    void rejectsDuplicateProviderRegistration() {
        assertThatThrownBy(() -> new PaymentProviderRegistry(
                List.of(provider("vnpay"), provider("vnpay")), "vnpay"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("vnpay");
    }

    private static PaymentProvider provider(String code) {
        PaymentProvider provider = mock(PaymentProvider.class);
        when(provider.code()).thenReturn(code);
        return provider;
    }
}
