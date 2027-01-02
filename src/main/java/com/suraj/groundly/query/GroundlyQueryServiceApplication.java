package com.suraj.groundly.query;

import com.suraj.groundly.query.config.AnswerWatchProperties;
import com.suraj.groundly.query.config.ConversationProperties;
import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.config.HttpClientProperties;
import com.suraj.groundly.query.config.LlmProperties;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.QuestionRewriteProperties;
import com.suraj.groundly.query.config.RetrievalProperties;
import com.suraj.groundly.query.config.SavedAnswerProperties;
import com.suraj.groundly.query.config.SecurityProperties;
import com.suraj.groundly.query.config.SlackProperties;
import com.suraj.groundly.query.config.TranscriptionProperties;
import com.suraj.groundly.query.config.UsageLimitProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({
    AnswerWatchProperties.class,
    HttpClientProperties.class,
    EmbeddingServiceProperties.class,
    LlmProperties.class,
    ConversationProperties.class,
    QuestionRewriteProperties.class,
    QueryProperties.class,
    RetrievalProperties.class,
    SavedAnswerProperties.class,
    SecurityProperties.class,
    SlackProperties.class,
    TranscriptionProperties.class,
    UsageLimitProperties.class
})
public class GroundlyQueryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GroundlyQueryServiceApplication.class, args);
    }
}
