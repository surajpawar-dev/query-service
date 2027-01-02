package com.suraj.groundly.query.common;

public final class ApiPaths {

    public static final String QUERY_BASE = "/api/v1/query";
    public static final String QUERY_STREAM = "/stream";

    public static final String CONVERSATIONS = "/api/v1/conversations";
    public static final String CONVERSATION_BY_ID = "/{id}";
    public static final String CONVERSATION_SEARCH = "/search";
    public static final String ANSWER_FEEDBACK = "/{id}/messages/{messageId}/feedback";
    public static final String CONVERSATION_SHARE = "/{id}/share";
    public static final String CLAIMS = "/api/v1/claims";
    public static final String CLAIMS_CHECK = "/check";
    public static final String ANSWERS = "/api/v1/answers";
    public static final String ANSWERS_AFFECTED = "/affected";
    public static final String ANSWERS_SAVED = "/saved";
    public static final String WATCHES = "/api/v1/watches";
    public static final String WATCH_BY_ID = "/{id}";
    public static final String WATCH_SEEN = "/{id}/seen";
    public static final String WATCHES_CHECK = "/check";
    public static final String SHARES = "/api/v1/shares";
    public static final String SHARE_BY_TOKEN = "/{token}";
    public static final String SHARED = "/api/v1/shared";
    public static final String SHARED_VIEW = "/api/v1/shared/*";
    public static final String SHARED_CONTINUE = "/{token}/continue";
    public static final String FEEDBACK = "/api/v1/feedback";
    public static final String USAGE = "/api/v1/usage";

    /** The signed-in person's own data, for account download and delete. */
    public static final String MY_DATA = "/api/v1/me/data";

    public static final String TRANSCRIPTIONS = "/api/v1/transcriptions";
    public static final String TRANSCRIPTION_CONFIG = "/config";
    public static final String SLACK = "/api/v1/slack";
    public static final String SLACK_ALL = "/api/v1/slack/**";
    public static final String SLACK_COMMANDS = "/commands";
    public static final String SLACK_EVENTS = "/events";

    public static final String ACTUATOR_HEALTH_ROOT = "/actuator/health";
    public static final String ACTUATOR_HEALTH = "/actuator/health/**";
    public static final String ACTUATOR_INFO = "/actuator/info";
    public static final String ACTUATOR_PROMETHEUS = "/actuator/prometheus";
    public static final String OPENAPI = "/v3/api-docs/**";
    public static final String SWAGGER_UI = "/swagger-ui/**";
    public static final String SWAGGER_HTML = "/swagger-ui.html";

    private ApiPaths() {}
}
