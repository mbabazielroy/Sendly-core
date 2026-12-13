FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
LABEL org.opencontainers.image.version="1.0.0" org.opencontainers.image.description="Sendly Core local simulation only"
# Verify repository signatures with the image trust keys. The optional public CA bundle is build-only.
RUN --mount=type=secret,id=build_ca \
    if [ -f /run/secrets/build_ca ]; then export SSL_CERT_FILE=/run/secrets/build_ca; fi && \
    apk add --no-cache --upgrade "busybox>=1.37.0-r32" "busybox-binsh>=1.37.0-r32" "ssl_client>=1.37.0-r32" \
    "libcrypto3>=3.5.10-r0" "libssl3>=3.5.10-r0" "openssl>=3.5.10-r0" "libexpat>=2.11.0-r0" "sqlite-libs>=3.54.1-r0" "zlib>=1.4-r0"
WORKDIR /app
COPY --chown=10001:10001 backend/target/core-*.jar app.jar
COPY --chown=10001:10001 frontend/dist/ public/
USER 10001:10001
ENTRYPOINT ["java","-jar","app.jar"]
