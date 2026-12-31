package com.suraj.rag.query;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.rag.query.service.QueryOrchestrationService;
import com.suraj.rag.query.support.PostgresSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class RagQueryServiceApplicationTests extends PostgresSupport {

    @Autowired private QueryOrchestrationService queryOrchestrationService;

    @Test
    void contextLoads() {
        assertThat(queryOrchestrationService).isNotNull();
    }
}
