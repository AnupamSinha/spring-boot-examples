CREATE TABLE IF NOT EXISTS orders (
    id           BIGINT       PRIMARY KEY,
    customer_id  VARCHAR(64)  NOT NULL,
    status       VARCHAR(16)  NOT NULL,
    total_cents  BIGINT       NOT NULL,
    created_at   TIMESTAMP    NOT NULL
);

-- Conversation ownership: the conversation id is a security boundary.
CREATE TABLE IF NOT EXISTS agent_conversation (
    id          VARCHAR(36)  PRIMARY KEY,
    user_id     VARCHAR(64)  NOT NULL,
    created_at  TIMESTAMP    NOT NULL
);

-- Table used by Spring AI's JdbcChatMemoryRepository (HSQLDB dialect SQL, valid on H2).
CREATE TABLE IF NOT EXISTS SPRING_AI_CHAT_MEMORY (
    conversation_id VARCHAR(36)  NOT NULL,
    content         CLOB         NOT NULL,
    type            VARCHAR(10)  NOT NULL,
    timestamp       TIMESTAMP    DEFAULT CURRENT_TIMESTAMP NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_chat_memory_conv ON SPRING_AI_CHAT_MEMORY (conversation_id, timestamp);

-- One row per tool call the agent attempted, including rejected and blocked ones.
CREATE TABLE IF NOT EXISTS agent_tool_audit (
    id               BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    request_id       VARCHAR(36)   NOT NULL,
    conversation_id  VARCHAR(36)   NOT NULL,
    user_id          VARCHAR(64)   NOT NULL,
    tool_name        VARCHAR(100)  NOT NULL,
    arguments        VARCHAR(4000),
    result_summary   VARCHAR(500),
    outcome          VARCHAR(24)   NOT NULL,
    success          BOOLEAN       NOT NULL,
    duration_ms      INTEGER       NOT NULL,
    created_at       TIMESTAMP     NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_audit_conversation ON agent_tool_audit (conversation_id, created_at);
CREATE INDEX IF NOT EXISTS idx_audit_user_time ON agent_tool_audit (user_id, created_at);

-- A state-changing tool call waiting for a human decision.
CREATE TABLE IF NOT EXISTS agent_pending_action (
    id               VARCHAR(36)    PRIMARY KEY,
    conversation_id  VARCHAR(36)    NOT NULL,
    user_id          VARCHAR(64)    NOT NULL,
    tool_call_id     VARCHAR(100)   NOT NULL,
    tool_name        VARCHAR(100)   NOT NULL,
    arguments        VARCHAR(4000)  NOT NULL,
    turn_json        CLOB           NOT NULL,
    status           VARCHAR(16)    NOT NULL,
    created_at       TIMESTAMP      NOT NULL,
    expires_at       TIMESTAMP      NOT NULL
);
