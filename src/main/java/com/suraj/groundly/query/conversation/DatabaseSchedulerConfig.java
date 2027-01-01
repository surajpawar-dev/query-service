package com.suraj.groundly.query.conversation;

import com.suraj.groundly.query.config.ConversationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

/**
 * A bounded pool for blocking database calls, so they never run on the event loop and a slow
 * database cannot take every thread.
 */
@Configuration
public class DatabaseSchedulerConfig {

    public static final String DATABASE_SCHEDULER = "databaseScheduler";
    private static final String THREAD_PREFIX = "query-db";

    @Bean(name = DATABASE_SCHEDULER, destroyMethod = "dispose")
    Scheduler databaseScheduler(ConversationProperties properties) {
        return Schedulers.newBoundedElastic(
                properties.databaseThreads(), properties.databaseQueueSize(), THREAD_PREFIX);
    }
}
