# Spring Boot 4.2.0 Pin Audit

Pins and checks the defaults that changed in Spring Boot 4.2.0. Companion to the Medium post "Spring Boot 4.2.0 Moved Six Things You Probably Never Pinned".

## What is here

| File | Purpose |
|---|---|
| `pom.xml` | Boot 4.2.0 with the buildpack `builder` and `runImage` pinned, and `BP_SPRING_CLOUD_BINDINGS_DISABLED=true` |
| `scripts/check-bom-pins.sh` | Lists artifacts managed by one Boot BOM but not another |
| `ProxyDefaultsTest` | Starts embedded Tomcat and prints how redirects behave behind a proxy |
| `CHECKLIST.md` | Pre-upgrade checklist |

## Run it

```bash
mvn test
scripts/check-bom-pins.sh 4.1.0 4.2.0
```

## Results on 2026-12-01 (Java 24, Maven 3.9.10, macOS)

BOM diff, 4.1.0 to 4.2.0 (no longer managed):
```
com.google.api.grpc:proto-google-common-protos
io.micrometer:micrometer-registry-stackdriver
org.codehaus.janino:commons-compiler
org.codehaus.janino:commons-compiler-jdk
org.codehaus.janino:janino
```

Redirect behind a proxy (`X-Forwarded-Host: shop.example.com`, `X-Forwarded-Proto: https`, `X-Forwarded-Prefix: /api`):
```
default                          Location=/new
use-relative-redirects=false     Location=https://shop.example.com/new
```
Tomcat's `web-server` strategy with `use-prefix=true` fails startup with
`Tomcat does not support RFC 7239 or 'prefix' forwarded header`.

## Not verified here

The image build (`mvn spring-boot:build-image`) was not run because Docker was not available on the machine used. The pinned tags were checked against Docker Hub on 2026-12-01. Run the image build yourself before relying on it.
