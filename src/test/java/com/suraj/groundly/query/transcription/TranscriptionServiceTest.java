package com.suraj.groundly.query.transcription;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TranscriptionServiceTest {

    @Test
    void turnsABrowserLanguageIntoAHint() {
        assertThat(TranscriptionService.languageHint("hi-IN")).isEqualTo("hi");
        assertThat(TranscriptionService.languageHint("EN_gb")).isEqualTo("en");
        assertThat(TranscriptionService.languageHint("fil")).isEqualTo("fil");
    }

    @Test
    void ignoresAMissingOrOddLanguage() {
        assertThat(TranscriptionService.languageHint(null)).isNull();
        assertThat(TranscriptionService.languageHint("  ")).isNull();
        assertThat(TranscriptionService.languageHint("hindi")).isNull();
        assertThat(TranscriptionService.languageHint("1a")).isNull();
    }
}
