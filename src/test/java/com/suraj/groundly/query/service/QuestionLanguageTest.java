package com.suraj.groundly.query.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QuestionLanguageTest {

    @Test
    void namesTheMainScriptWhenItIsNotLatin() {
        assertThat(QuestionLanguage.nonLatinScript("छुट्टी के कितने दिन मिलते हैं?"))
                .contains("Devanagari");
        assertThat(QuestionLanguage.nonLatinScript("ما هي سياسة الاسترداد؟")).contains("Arabic");
        assertThat(QuestionLanguage.nonLatinScript("退款政策是什么？")).contains("Chinese characters");
        assertThat(QuestionLanguage.nonLatinScript("환불 정책이 무엇인가요?")).contains("Korean Hangul");
    }

    @Test
    void aFewForeignLettersDoNotChangeTheLanguage() {
        assertThat(QuestionLanguage.nonLatinScript("What does the word नमस्ते mean in the guide?"))
                .isEmpty();
        assertThat(QuestionLanguage.nonLatinScript("INV-3122 का total कितना है?"))
                .contains("Devanagari");
    }

    @Test
    void latinScriptAndEmptyQuestionsHaveNoScript() {
        assertThat(QuestionLanguage.nonLatinScript("What is the refund rule?")).isEmpty();
        assertThat(QuestionLanguage.nonLatinScript("refund kitne din me milta hai?")).isEmpty();
        assertThat(QuestionLanguage.nonLatinScript("12345 ?")).isEmpty();
        assertThat(QuestionLanguage.nonLatinScript(" ")).isEmpty();
        assertThat(QuestionLanguage.nonLatinScript(null)).isEmpty();
    }

    @Test
    void theRuleAsksForTheQuestionsLanguage() {
        assertThat(QuestionLanguage.answerRule("रिफंड नियम क्या है?"))
                .contains("same language as the question")
                .contains("Devanagari script");
        assertThat(QuestionLanguage.answerRule("refund kitne din me milta hai?"))
                .contains("same language as the question")
                .contains("Hindi written in English letters");
    }
}
