# Spring Boot Auto-Configuration Audit
A small web + JPA (H2) + actuator application with the tooling to see what Spring Boot auto-configuration creates, switch parts of it off, and measure the effect on your own application.
## Features
- `BufferingApplicationStartup` installed in `main()`, so `/actuator/startup` and `StartupProfiler` can read every recorded startup step
- `StartupProfiler`: returns the N slowest startup steps (durations include child steps; reading does not drain the buffer); logged once the application is ready
- `AutoConfigAuditService`: summarises the `ConditionEvaluationReport` (positive and negative matches, user exclusions) and counts bean definitions per package without instantiating any bean; logged at `ApplicationReadyEvent` and served at `/actuator/autoconfigaudit`
- `BeanInventoryService`: groups bean definitions by defining class and classifies them as application, auto-configuration or other; served at `/actuator/beaninventory`. This is a heuristic (see below)
- `slim` profile: `spring.autoconfigure.exclude` removes `MailSenderAutoConfiguration` and `JmxAutoConfiguration`; tests prove the beans exist in the default configuration and are absent in `slim`
- `lazy` profile: `spring.main.lazy-initialization=true`; a test shows a bean is not created until first use, and another shows the pitfall that creation failures surface late
- `AuditBannerAutoConfiguration`: a custom auto-configuration registered in `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, gated by `@ConditionalOnProperty` and backing off through `@ConditionalOnMissingBean`; tested with `ApplicationContextRunner` (on, off, property missing, user override)
## Tech Stack
- Java 21
- Spring Boot 3.5.0
- Spring Web, Spring Data JPA, Validation, Actuator, Mail (present only so there is something to exclude)
- H2 (in-memory)
- JUnit 5, `ApplicationContextRunner`, MockMvc
## Running
```bash
# Run the application with the startup buffer installed (main() sets it up)
mvn spring-boot:run

# Print Spring Boot's Conditions Evaluation Report to the console
mvn spring-boot:run -Dspring-boot.run.arguments=--debug

# Exclude the unused auto-configurations
mvn spring-boot:run -Dspring-boot.run.profiles=slim

# Create singleton beans on first use instead of at startup
mvn spring-boot:run -Dspring-boot.run.profiles=lazy

# Run the tests (no Docker, no external services)
mvn test
```
Inspect a running instance:
```bash
# Why does a bean exist, and which auto-configurations were skipped?
curl -s localhost:8080/actuator/conditions | jq '.contexts[].positiveMatches | keys[]'
curl -s localhost:8080/actuator/conditions | jq '.contexts[].negativeMatches | keys[]'

# Every bean in the context
curl -s localhost:8080/actuator/beans | jq '[.contexts[].beans | to_entries[]] | length'

# Recorded startup steps (needs the BufferingApplicationStartup from main())
curl -s localhost:8080/actuator/startup | jq '.timeline.events | length'
curl -s localhost:8080/actuator/startup | jq '[.timeline.events[] | {name: .startupStep.name, duration: .duration}] | sort_by(.duration) | reverse | .[0:15]'
```
Compare the default run with `-Dspring-boot.run.profiles=slim` and `lazy` using these endpoints and the startup log lines on your own machine. This module deliberately reports no timings or memory figures: they depend on your hardware and dependencies, so measure them yourself.

`/actuator/startup` only exists when the application is started through `main()`, which installs the buffer. Tests start the context without it, so the startup endpoint is not available there.
## Endpoints
| Endpoint | Description |
|----------|-------------|
| GET /api/products | List products |
| POST /api/products | Create a product, body `{"name":"Keyboard","priceCents":4900}`; 400 for a blank name or a negative price |
| GET /api/products/report | Product count and total price; backed by `ProductReportService`, used by the lazy-initialization test |
| GET /actuator/autoconfigaudit | Positive and negative auto-configuration matches, user exclusions, bean definitions per package |
| GET /actuator/beaninventory | Bean definitions grouped by defining class and category (heuristic) |
| GET /actuator/conditions | Spring Boot's conditions report (positive matches, negative matches, exclusions) |
| GET /actuator/beans | All beans in the context |
| GET /actuator/startup | Buffered startup steps |
| GET /actuator/health, /actuator/info | Health and info |

### Things to know
- **Excluding is not free of side effects.** The default configuration turns JMX on (`spring.jmx.enabled=true`, off in stock Spring Boot) only so `JmxAutoConfiguration` visibly matches. Excluding that class while leaving `spring.jmx.enabled=true` makes the application fail to start, because the actuator's JMX endpoint support still needs an `MBeanServer`. The `slim` profile therefore also sets `spring.jmx.enabled=false`. Always re-check the conditions report after excluding.
- **Lazy initialization moves failures.** With `lazy`, a bean whose creation fails (an unreachable client, a bad configuration) no longer stops startup. It fails the first time something needs it, which may be a user request. `LazyInitializationTest` shows both behaviours.
- **The bean inventory is a heuristic.** Spring does not record which auto-configuration produced a bean. The defining class comes from the `@Bean` method's declaring class, else the factory bean's class, else the bean class, else the class parsed from the resource description. A class is "auto-configuration" if its outer class is listed in an `AutoConfiguration.imports` file, "application" if it is in the application's packages, otherwise "other" (mostly Spring Framework infrastructure). Beans registered by an `ImportBeanDefinitionRegistrar`, such as `@EnableConfigurationProperties` properties beans, are attributed to their own class, and singletons registered without a bean definition are not listed. Confirm with `/actuator/conditions`.
- **Counts by package use the declared bean type** (without creating beans), so they describe where a bean's class lives, not which auto-configuration defined it.
## Blog Post
Full explanation and walkthrough:
[https://anupamsinha.github.io/posts/spring-boot-autoconfiguration-cost-runtime/](https://anupamsinha.github.io/posts/spring-boot-autoconfiguration-cost-runtime/)
