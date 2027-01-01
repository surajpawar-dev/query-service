package com.suraj.groundly.query.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.repository.DailyUsageRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DailyUsageStoreTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-31");

    private final DailyUsageRepository repository = mock(DailyUsageRepository.class);
    private final DailyUsageStore store = new DailyUsageStore(repository);

    @Test
    void aCountedQuestionClearsCountsOlderThanAMonth() {
        when(repository.countQuestion("asha", TODAY, 5)).thenReturn(1);

        assertThat(store.countQuestion("asha", TODAY, 5)).isTrue();
        verify(repository).deleteBefore("asha", TODAY.minusDays(DailyUsageStore.DAYS_KEPT));
    }

    @Test
    void aRefusedQuestionChangesNothing() {
        when(repository.countQuestion("asha", TODAY, 5)).thenReturn(0);

        assertThat(store.countQuestion("asha", TODAY, 5)).isFalse();
        verify(repository, never()).deleteBefore(anyString(), any());
    }

    @Test
    void aDayWithNoQuestionsCountsAsZero() {
        when(repository.questionsOn("asha", TODAY)).thenReturn(Optional.empty());

        assertThat(store.questionsOn("asha", TODAY)).isZero();
    }
}
