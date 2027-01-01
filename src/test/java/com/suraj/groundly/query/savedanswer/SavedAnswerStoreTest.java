package com.suraj.groundly.query.savedanswer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.config.SavedAnswerProperties;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.SavedAnswer;
import com.suraj.groundly.query.repository.SavedAnswerRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SavedAnswerStoreTest {

    private static final Instant NOW = Instant.parse("2026-12-31T10:00:00Z");
    private static final SavedAnswerKey KEY =
            SavedAnswerKey.of("When is rent due?", QueryMode.ALL_DOCUMENTS, 5, true, null);

    private final SavedAnswerRepository repository = mock(SavedAnswerRepository.class);
    private final SavedAnswerStore store =
            new SavedAnswerStore(
                    repository,
                    new SavedAnswerProperties(true, Duration.ofHours(6)),
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void onlyAnAnswerThatIsStillFreshIsFound() {
        SavedAnswer fresh = saved(NOW.plusSeconds(1));
        when(repository.findByOwnerIdAndCacheKey("asha", KEY.cacheKey()))
                .thenReturn(Optional.of(fresh));
        assertThat(store.find("asha", KEY)).contains(fresh);

        when(repository.findByOwnerIdAndCacheKey("asha", KEY.cacheKey()))
                .thenReturn(Optional.of(saved(NOW)));
        assertThat(store.find("asha", KEY)).isEmpty();
    }

    @Test
    void aNewAnswerIsKeptForTheTimeToLiveAndOldOnesAreCleared() {
        when(repository.findByOwnerIdAndCacheKey("asha", KEY.cacheKey()))
                .thenReturn(Optional.empty());
        SourceChunk source =
                new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, "Rent", 0.9, Map.of());

        store.save("asha", KEY, "When is rent due?", "On Friday.", List.of(source));

        verify(repository).deleteExpired("asha", NOW);
        SavedAnswer kept = captured();
        assertThat(kept.getId()).isNotNull();
        assertThat(kept.getOwnerId()).isEqualTo("asha");
        assertThat(kept.getCacheKey()).isEqualTo(KEY.cacheKey());
        assertThat(kept.getQuestionHash()).isEqualTo(KEY.questionHash());
        assertThat(kept.getAnswer()).isEqualTo("On Friday.");
        assertThat(kept.getSources()).containsExactly(source);
        assertThat(kept.getCreatedAt()).isEqualTo(NOW);
        assertThat(kept.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(6)));
    }

    @Test
    void aFreshAnswerReplacesTheOneKeptBefore() {
        SavedAnswer earlier = saved(NOW.plusSeconds(60));
        UUID id = earlier.getId();
        when(repository.findByOwnerIdAndCacheKey("asha", KEY.cacheKey()))
                .thenReturn(Optional.of(earlier));

        store.save("asha", KEY, "When is rent due?", "On Monday.", List.of());

        SavedAnswer kept = captured();
        assertThat(kept.getId()).isEqualTo(id);
        assertThat(kept.getAnswer()).isEqualTo("On Monday.");
        assertThat(kept.getSources()).isNull();
    }

    @Test
    void forgettingAQuestionDropsEveryCopyOfIt() {
        store.forget("asha", "when is rent due");

        verify(repository).deleteByQuestion("asha", KEY.questionHash());
    }

    private SavedAnswer captured() {
        ArgumentCaptor<SavedAnswer> kept = ArgumentCaptor.forClass(SavedAnswer.class);
        verify(repository).save(kept.capture());
        return kept.getValue();
    }

    private static SavedAnswer saved(Instant expiresAt) {
        SavedAnswer answer = new SavedAnswer();
        answer.setId(UUID.randomUUID());
        answer.setExpiresAt(expiresAt);
        return answer;
    }
}
