package com.suraj.groundly.query.slack;

import com.suraj.groundly.query.config.SlackProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * Answers slash commands and mentions. Slack needs a reply within three seconds, so each request is
 * acknowledged at once and answered in the background. Only a set number of answers run at once;
 * past that, people are told to try again, so a busy channel can't queue work without end.
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "app.slack", name = "enabled", havingValue = "true")
public class SlackResponder {

    /** A slash command such as {@code /groundly How many leave days?}. */
    public record SlashCommand(String text, String responseUrl) {}

    /** A message that mentions the app; the answer goes in that message's thread. */
    public record Mention(String eventId, String channel, String ts, String threadTs, String text) {

        String replyThread() {
            return threadTs == null || threadTs.isBlank() ? ts : threadTs;
        }
    }

    /** Slack sends an event again when it thinks the first delivery failed. */
    private static final Duration REMEMBER_EVENTS_FOR = Duration.ofMinutes(10);

    private static final int EVENTS_BEFORE_CLEANUP = 500;

    static final String MENTION_HELP =
            "Mention me with a question about your documents, like \"@Groundly what is the"
                    + " refund window?\"";

    private final SlackAnswerService answers;
    private final SlackClient slack;
    private final SlackProperties properties;
    private final Clock clock;
    private final Semaphore slots;
    private final Map<String, Instant> seenEvents = new ConcurrentHashMap<>();

    public SlackResponder(
            SlackAnswerService answers,
            SlackClient slack,
            SlackProperties properties,
            Clock clock) {
        this.answers = answers;
        this.slack = slack;
        this.properties = properties;
        this.clock = clock;
        this.slots = new Semaphore(properties.maxConcurrentAnswers());
    }

    /**
     * The immediate reply to a slash command; the answer follows at the command's reply address.
     */
    public Map<String, Object> command(SlashCommand command) {
        String question = command.text() == null ? "" : command.text().strip();
        if (question.isEmpty()) {
            return ephemeral(SlackMessages.HELP);
        }
        String visibility =
                properties.commandAnswersInChannel()
                        ? SlackMessages.IN_CHANNEL
                        : SlackMessages.EPHEMERAL;
        Mono<Void> work =
                answers.answer(question)
                        .map(
                                answer -> {
                                    Map<String, Object> message =
                                            SlackMessages.answer(
                                                    answer, question, true, properties.appUrl());
                                    message.put(SlackMessages.RESPONSE_TYPE, visibility);
                                    return message;
                                })
                        .onErrorResume(failure -> Mono.just(ephemeral(failed(failure))))
                        .flatMap(message -> slack.reply(command.responseUrl(), message));
        if (!start(work)) {
            return ephemeral(SlackMessages.BUSY);
        }
        return ephemeral(SlackMessages.WORKING);
    }

    /** Answers a mention in its thread, once per event however often Slack sends it. */
    public void mention(Mention mention) {
        if (!firstTime(mention.eventId())) {
            return;
        }
        String question = SlackText.withoutMentions(mention.text());
        String thread = mention.replyThread();
        if (question.isEmpty()) {
            send(mention.channel(), thread, SlackMessages.note(MENTION_HELP));
            return;
        }
        Mono<Void> work =
                answers.answer(question)
                        .map(
                                answer ->
                                        SlackMessages.answer(
                                                answer, question, false, properties.appUrl()))
                        .onErrorResume(failure -> Mono.just(SlackMessages.note(failed(failure))))
                        .flatMap(message -> slack.post(mention.channel(), thread, message));
        if (!start(work)) {
            send(mention.channel(), thread, SlackMessages.note(SlackMessages.BUSY));
        }
    }

    private boolean start(Mono<Void> work) {
        if (!slots.tryAcquire()) {
            return false;
        }
        work.doFinally(signal -> slots.release())
                .subscribe(
                        done -> {},
                        failure ->
                                log.warn(
                                        "Could not send an answer to Slack: {}",
                                        failure.toString()));
        return true;
    }

    private void send(String channel, String thread, Map<String, Object> message) {
        slack.post(channel, thread, message)
                .subscribe(
                        done -> {},
                        failure ->
                                log.warn("Could not send a note to Slack: {}", failure.toString()));
    }

    private boolean firstTime(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return true;
        }
        Instant now = clock.instant();
        if (seenEvents.size() > EVENTS_BEFORE_CLEANUP) {
            seenEvents.values().removeIf(seen -> seen.isBefore(now.minus(REMEMBER_EVENTS_FOR)));
        }
        return seenEvents.putIfAbsent(eventId, now) == null;
    }

    private static String failed(Throwable failure) {
        String message = SlackMessages.failureOf(failure);
        if (message.equals(SlackMessages.FAILED) || message.equals(SlackMessages.SETUP_PROBLEM)) {
            log.warn("A Slack question could not be answered: {}", failure.toString());
        }
        return message;
    }

    private static Map<String, Object> ephemeral(String text) {
        Map<String, Object> message = SlackMessages.note(text);
        message.put(SlackMessages.RESPONSE_TYPE, SlackMessages.EPHEMERAL);
        return message;
    }
}
