package com.suraj.rag.query;

import com.suraj.rag.query.config.ConversationProperties;
import com.suraj.rag.query.config.EmbeddingServiceProperties;
import com.suraj.rag.query.config.HttpClientProperties;
import com.suraj.rag.query.config.LlmProperties;
import com.suraj.rag.query.config.QueryProperties;
import com.suraj.rag.query.config.QuestionRewriteProperties;
import com.suraj.rag.query.config.RetrievalProperties;
import com.suraj.rag.query.config.SavedAnswerProperties;
import com.suraj.rag.query.config.SecurityProperties;
import com.suraj.rag.query.config.UsageLimitProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({
    HttpClientProperties.class,
    EmbeddingServiceProperties.class,
    LlmProperties.class,
    ConversationProperties.class,
    QuestionRewriteProperties.class,
    QueryProperties.class,
    RetrievalProperties.class,
    SavedAnswerProperties.class,
    SecurityProperties.class,
    UsageLimitProperties.class
})
public class RagQueryServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagQueryServiceApplication.class, args);
    }
}
