package com.cinema.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.openai.errors.OpenAIException;
import com.cinema.ai.config.CatalogProperties;
import com.cinema.ai.dto.CatalogQuery;
import com.cinema.ai.dto.ChatCard;
import com.cinema.ai.dto.ChatMessage;
import com.cinema.ai.dto.ChatRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.ChatOptions;

class ChatServiceTest {
    private final ChatCard card = new ChatCard(UUID.randomUUID(), "Phim A", "https://catalog.example.test/a.jpg", 100, null);
    private final ChatModel model = mock(ChatModel.class);
    private final CatalogQueryService queries = mock(CatalogQueryService.class);
    private final CatalogProperties properties = new CatalogProperties("http://movies", "http://cinemas",
            "Asia/Ho_Chi_Minh", Duration.ofSeconds(1), Duration.ofSeconds(2), 40, 80);
    private final ChatService service = new ChatService(ChatClient.builder(model), queries, properties);

    @Test
    void queriesCatalogBetweenModelCallsAndPassesOnlyVerifiedFactsAndCurrentQuestionToAnswer() {
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenReturn(response("""
                ```json
                {"intent":"SHOWTIMES","movieQuery":"Phim A","dateFrom":"2026-11-14",
                 "dateTo":"2026-11-14","timeFrom":"19:00:00"}
                ```
                """), response("Phim A có suất lúc 19:00."));
        when(queries.answer(any())).thenReturn(new CatalogQueryService.Result(
                "Dữ liệu thật: 19:00\n" + CatalogQueryService.SHOWTIME_ADVISORY, true, List.of(card)));
        var response = service.chat(new ChatRequest("Còn tối mai?", List.of(
                new ChatMessage(ChatMessage.Role.USER, "Tìm phim A"))));
        assertThat(response.message()).isEqualTo("Phim A có suất lúc 19:00.\n" + CatalogQueryService.SHOWTIME_ADVISORY);
        assertThat(response.cards()).containsExactly(card);
        ArgumentCaptor<CatalogQuery> query = ArgumentCaptor.forClass(CatalogQuery.class);
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        var calls = inOrder(model, queries);
        calls.verify(model).call(prompt.capture());
        calls.verify(queries).answer(query.capture());
        calls.verify(model).call(prompt.capture());
        verify(model, times(2)).call(any(Prompt.class));
        assertThat(query.getValue().dateFrom()).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(query.getValue().movieQuery()).isEqualTo("Phim A");
        assertThat(prompt.getAllValues().getFirst().getInstructions()).hasSize(3);
        assertThat(prompt.getAllValues().getFirst().getSystemMessage().getText()).contains("Ngày hiện tại", "schema");
        var synthesis = prompt.getAllValues().getLast();
        assertThat(synthesis.getInstructions()).hasSize(2);
        assertThat(synthesis.getUserMessage().getText())
                .contains("Còn tối mai?", "Dữ liệu thật: 19:00")
                .doesNotContain("Tìm phim A", card.posterUrl(), CatalogQueryService.SHOWTIME_ADVISORY);
    }

    @Test
    void acceptsEmptyOptionalFieldsFromARealModelResponseShape() {
        respond("""
                {"intent":"MOVIES","movieQuery":"Film Ticket Fixture","genre":"","city":"",
                 "cinemaQuery":"","status":"","dateFrom":"","dateTo":"","timeFrom":"","timeTo":""}
                """);
        var query = new CatalogQuery(CatalogQuery.Intent.MOVIES, "Film Ticket Fixture", null, null, null,
                null, null, null, null, null);
        when(queries.answer(query)).thenReturn(new CatalogQueryService.Result("Không có kết quả"));

        assertThat(service.chat(new ChatRequest("Phim Film Ticket Fixture dài bao nhiêu phút?", List.of())).message())
                .isEqualTo("Không có kết quả");
        verify(queries).answer(query);
    }

    @Test
    void keepsVerifiedDataWhenTheAnswerProviderFails() {
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenReturn(response("{\"intent\":\"MOVIES\"}"))
                .thenThrow(mock(OpenAIException.class));
        when(queries.answer(any())).thenReturn(new CatalogQueryService.Result("Dữ liệu đã xác minh", true, List.of(card)));
        var response = service.chat(new ChatRequest("Phim nào đang chiếu?", List.of()));
        assertThat(response.message()).isEqualTo("Dữ liệu đã xác minh");
        assertThat(response.cards()).containsExactly(card);
        verify(model, times(2)).call(any(Prompt.class));
    }

    @Test
    void incompleteExtractionAsksForRetryBeforeCallingCatalog() {
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(
                new AssistantMessage(""), ChatGenerationMetadata.builder().finishReason("LENGTH").build()))));
        assertThat(service.chat(new ChatRequest("Phim A dài bao lâu?", List.of())).message())
                .contains("thử lại");
        verifyNoInteractions(queries);
    }

    @Test
    void skipsAnswerModelWhenThereAreNoCatalogFactsToCompose() {
        respond("{\"intent\":\"MOVIES\"}");
        when(queries.answer(any())).thenReturn(new CatalogQueryService.Result("Không có kết quả"));
        assertThat(service.chat(new ChatRequest("Tìm phim", List.of())).message()).isEqualTo("Không có kết quả");
        verify(model).call(any(Prompt.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not JSON", "null", "{}", "{\"intent\":0}", "{\"intent\":\"DELETE_DATABASE\"}",
            "{\"intent\":\"MOVIES\",\"url\":\"http://internal/admin\"}",
            "{\"intent\":\"SHOWTIMES\",\"dateFrom\":\"2026-02-30\"}",
            "{\"intent\":\"MOVIES\"} {\"intent\":\"CINEMAS\"}"})
    void malformedOutputCannotTriggerApiOrchestration(String output) {
        respond(output);
        // Null/absent intent is also validated before orchestration.
        assertThat(service.chat(new ChatRequest("Tra cứu", List.of())).message())
                .isEqualTo(CatalogQueryService.CLARIFICATION);
        verifyNoInteractions(queries);
    }

    private void respond(String text) {
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenReturn(response(text));
    }

    private ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
