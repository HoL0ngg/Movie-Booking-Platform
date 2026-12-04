package com.cinema.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.cinema.ai.dto.ChatCard;
import com.cinema.ai.dto.ChatResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"spring.ai.model.chat=openai", "spring.ai.openai.api-key=fake-no-inference"})
class AiOpenRouterStartupTest {
    @Autowired ApplicationContext context;
    @Autowired JsonMapper mapper;

    @Test
    void createsChatServiceWithFakeKeyWithoutInference() {
        assertThat(context.getBeansOfType(ChatService.class)).hasSize(1);
        assertThat(context.getEnvironment().getProperty("spring.ai.openai.base-url"))
                .isEqualTo("https://openrouter.ai/api/v1");
        assertThat(context.getEnvironment().getProperty("spring.ai.openai.chat.options.model"))
                .isEqualTo("openrouter/free");
    }

    @Test
    void chatResponseKeepsMessageAndSerializesShowtimeForTheWebClient() {
        UUID showtimeId = UUID.randomUUID();
        Instant start = Instant.parse("2026-12-05T12:30:00Z");
        var showtime = new ChatCard.Showtime(showtimeId, "Rạp Mẫu", start, "Asia/Ho_Chi_Minh");
        var card = new ChatCard(UUID.randomUUID(), "Phim Mẫu", null, null, showtime);
        var json = mapper.readTree(mapper.writeValueAsString(new ChatResponse("Có một suất.", List.of(card))));
        assertThat(json.path("message").asString()).isEqualTo("Có một suất.");
        assertThat(json.at("/cards/0/showtime/id").asString()).isEqualTo(showtimeId.toString());
        assertThat(json.at("/cards/0/showtime/startsAt").asString()).isEqualTo(start.toString());
    }
}
