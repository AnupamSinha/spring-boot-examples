# Spring Boot 4.2.0 Pre-Upgrade Pin Checklist

Source: [Spring Boot 4.2 Release Notes](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes)

## Build and image
- [ ] Set `builder` and `runImage` to specific tags or digests. 4.2 defaults to `paketobuildpacks/ubuntu-resolute-builder` (Ubuntu 26.04) and no longer pins the run image.
- [ ] To stay on the old builder, set `builder` to `paketobuildpacks/builder-noble-java-tiny`.
- [ ] Set `BP_SPRING_CLOUD_BINDINGS_DISABLED=true` if the image fails at startup with a missing `EnvironmentPostProcessor` class.
- [ ] Start the built image. A green unit-test run does not cover this.
- [ ] Re-run your image scanner against the new base OS.

## Dependencies
- [ ] Run `scripts/check-bom-pins.sh <old> 4.2.0` and declare versions for anything you use that dropped out (Janino, proto-google-common-protos, micrometer-registry-stackdriver).
- [ ] Run `mvn dependency:tree` and check for libraries you use without declaring.

## Properties to set explicitly
- [ ] `server.request.header.forwarded.strategy` (replaces `server.forward-headers-strategy`; setting both fails startup).
- [ ] `server.request.header.forwarded.use-prefix` if your proxy sends `X-Forwarded-Prefix`. It is ignored by default now.
- [ ] `server.tomcat.servlet.use-relative-redirects` (now `true`).
- [ ] `spring.data.redis.database` if you use `spring.data.redis.masterreplica.nodes`. The database is now applied instead of always using 0.
- [ ] `spring.webflux.multipart.max-disk-usage-per-part` (now 1MB) and `spring.webflux.multipart.max-parts` (now 50).

## Tests
- [ ] Tests that relied on the global Micrometer registry: `@AutoConfigureMetrics(useGlobalRegistry = true)`.
- [ ] Plan the move from `RestTemplate` and `TestRestTemplate` to `RestClient` and `RestTestClient` (deprecated in 4.2).
- [ ] Add `spring-boot-properties-migrator` and use its fail-on-warning setting in CI.
