package com.nameapp.service.menuimport;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonSchemaLocalValidation;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.*;
import com.anthropic.helpers.BetaMessageAccumulator;
import com.anthropic.models.beta.messages.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * Reads a menu with Claude: PDFs (also scanned ones), photos and web page text.
 * The answer is a {@link ScannedMenu} via structured output, so it always matches
 * the schema. Only active when an API key is configured.
 */
@Component
public class ClaudeMenuReader {

    private static final Logger log = LoggerFactory.getLogger(ClaudeMenuReader.class);

    /** PDFs up to this size are sent as they are (the API takes 32 MB per request, base64 adds a third). */
    private static final int MAX_PDF_BYTES = 20 * 1024 * 1024;
    private static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private static final String SYSTEM_PROMPT = """
            You read restaurant menus and turn them into a list of orderable items for a team lunch
            ordering app. Colleagues pick their dishes from this list and one person then orders by
            phone or online, so every entry must be something you can order, with its price.

            How to fill the list:
            - One entry per orderable dish or drink. Keep the menu's order.
            - Write names as they appear on the menu, in the menu's language; do not translate.
              Fix only obvious breaks such as a word split over two lines.
            - If the menu numbers its dishes, keep the number in front of the name ("23 Pizza Salami");
              people use it when they order by phone.
            - If a dish comes in several sizes or variants with their own price (small/large, Ø 26/32 cm,
              0,33 l/0,5 l, with chicken/with shrimps), make one entry per variant and add the variant in
              parentheses after the name, e.g. "Pizza Salami (Ø 32 cm)".
            - The description is optional: ingredients or side dishes as printed, shortened if long.
              Leave out allergen codes and additive numbers.
            - Leave out what can't be ordered on its own: opening hours, addresses, allergen legends,
              deposit notes, and surcharges for extras ("extra cheese +1,00 €").
            - Sections: give every dish the menu section it is listed under ("Mittagstisch", "Vorspeisen",
              "Pizza", "Getränke") as its category, and list each section once under categories, in menu
              order. Use the heading's short name, without dates, numbering or decoration
              ("Mittagskarte KW 49 (30.11.–04.12.)" becomes "Mittagskarte"), so the same section gets the
              same name next week. If the menu says when or how a section is offered ("Mo–Fr 11:30–14:30",
              "nur mittags", "nur zum Mitnehmen"), put that in the section's note. Weekday headings of a
              weekly menu ("Montag") are not sections: they become the dishes' days, and the weekly menu
              as a whole is one section if it has a heading. A menu without section headings gets an
              empty category for every dish and no sections.
            - Weekdays: some menus offer dishes only on certain days, typically a weekly lunch menu
              ("Montag: Schnitzel und Burger, Dienstag: Pizza") or notes like "only on Fridays". Give those
              dishes their weekdays. For a dated weekly menu, use the weekday of each date. Dishes that
              are always available get an empty list of days.
            - If the input contains no menu at all, return an empty list of items.
            """;

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final String effort;
    private final boolean fallbacks;
    private volatile AnthropicClient client;

    public ClaudeMenuReader(@Value("${yatta.menu-import.api-key:}") String apiKey,
                            @Value("${yatta.menu-import.base-url:}") String baseUrl,
                            @Value("${yatta.menu-import.model:claude-opus-5-5}") String model,
                            @Value("${yatta.menu-import.effort:medium}") String effort,
                            @Value("${yatta.menu-import.fallbacks:true}") boolean fallbacks) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = baseUrl != null ? baseUrl.trim() : "";
        this.model = model;
        this.effort = effort;
        this.fallbacks = fallbacks;
    }

    public boolean isEnabled() {
        return !apiKey.isEmpty();
    }

    private AnthropicClient client() {
        if (client == null) {
            synchronized (this) {
                if (client == null) {
                    AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                            .fromEnv()
                            .apiKey(apiKey)
                            .timeout(Duration.ofMinutes(5));
                    if (!baseUrl.isEmpty()) builder.baseUrl(baseUrl);
                    client = builder.build();
                }
            }
        }
        return client;
    }

    public ScannedMenu read(MenuSource source) {
        if (!isEnabled()) throw new IllegalStateException("No API key configured");

        StructuredMessageCreateParams.Builder<ScannedMenu> params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(64000L)
                .system(SYSTEM_PROMPT)
                .outputConfig(ScannedMenu.class, BetaOutputConfig.Effort.of(effort), JsonSchemaLocalValidation.YES)
                .addUserMessageOfContentBlockParams(List.of(
                        sourceBlock(source),
                        BetaContentBlockParam.ofText(instruction(source))));
        if (fallbacks) {
            // If a safety classifier declines the request, the API retries it on the
            // recommended fallback model instead of returning the refusal
            params.addBeta(FALLBACK_BETA).fallbacksDefault();
        }

        StructuredMessage<ScannedMenu> message;
        long started = System.currentTimeMillis();
        // Streamed so that long menus can't run into a request timeout
        try (StreamResponse<BetaRawMessageStreamEvent> stream = client().beta().messages().createStreaming(params.build())) {
            BetaMessageAccumulator accumulator = BetaMessageAccumulator.create();
            stream.stream().forEach(accumulator::accumulate);
            message = accumulator.message(ScannedMenu.class);
        } catch (UnauthorizedException | PermissionDeniedException e) {
            throw new MenuImportException("The AI recognition is not set up correctly (the API key was rejected).", e);
        } catch (RateLimitException | OverloadedException e) {
            throw new MenuImportException("The AI recognition is busy right now. Please try again in a minute.", e);
        } catch (ContentTooLargeException e) {
            throw new MenuImportException("The file is too large for the AI recognition. "
                    + "Please upload a smaller file or only the pages with the menu.", e);
        } catch (BadRequestException e) {
            throw new MenuImportException("The AI recognition couldn't take this file ("
                    + e.getMessage() + ").", e);
        } catch (AnthropicServiceException e) {
            throw new MenuImportException("The AI recognition is not available right now (error "
                    + e.statusCode() + "). Please try again later.", e);
        } catch (AnthropicIoException e) {
            throw new MenuImportException("The AI recognition could not be reached. Please try again later.", e);
        }

        BetaStopReason stop = message.stopReason().orElse(null);
        log.info("Menu import: read {} with {} in {} ms, stop reason {}, {} input / {} output tokens",
                source.getLabel(), message.model().asString(), System.currentTimeMillis() - started, stop,
                message.usage().inputTokens(), message.usage().outputTokens());

        if (BetaStopReason.REFUSAL.equals(stop)) {
            throw new MenuImportException("The AI recognition declined to read this file.");
        }
        if (BetaStopReason.MAX_TOKENS.equals(stop)) {
            throw new MenuImportException("The menu is too long to read in one go. "
                    + "Please import it in parts (e.g. a few pages of the PDF at a time).");
        }
        try {
            return message.content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(StructuredTextBlock::text)
                    .findFirst()
                    .orElseThrow(() -> new MenuImportException("The AI recognition gave no answer."));
        } catch (AnthropicInvalidDataException e) {
            throw new MenuImportException("The AI recognition gave an answer that could not be read.", e);
        }
    }

    private static BetaContentBlockParam sourceBlock(MenuSource source) {
        switch (source.getKind()) {
            case PDF:
                if (source.getBytes().length <= MAX_PDF_BYTES) {
                    return BetaContentBlockParam.ofDocument(BetaRequestDocumentBlock.builder()
                            .base64Source(Base64.getEncoder().encodeToString(source.getBytes()))
                            .build());
                }
                // Very large PDFs: only their text layer
                String pdfText = MenuSourceLoader.pdfText(source.getBytes());
                if (pdfText.isBlank()) {
                    throw new MenuImportException("This PDF is larger than 20 MB and has no text to read. "
                            + "Please upload a smaller file or photos of the menu.");
                }
                return textDocument(pdfText);
            case IMAGE:
                return BetaContentBlockParam.ofImage(BetaBase64ImageSource.builder()
                        .data(Base64.getEncoder().encodeToString(source.getBytes()))
                        .mediaType(BetaBase64ImageSource.MediaType.of(source.getMediaType()))
                        .build());
            default:
                return textDocument(source.getText());
        }
    }

    private static BetaContentBlockParam textDocument(String text) {
        return BetaContentBlockParam.ofDocument(BetaRequestDocumentBlock.builder()
                .textSource(text)
                .build());
    }

    private static String instruction(MenuSource source) {
        switch (source.getKind()) {
            case PDF:
                return "This PDF is the menu. List all orderable items.";
            case IMAGE:
                return "This photo shows the menu. List all orderable items you can read.";
            default:
                return "This is the text of the restaurant's web page " + source.getLabel()
                        + ". List all orderable items of the menu on it.";
        }
    }
}
