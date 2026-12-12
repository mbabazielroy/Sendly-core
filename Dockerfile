FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --chown=10001:10001 backend/target/core-*.jar app.jar
COPY --chown=10001:10001 frontend/dist/ public/
USER 10001:10001
ENTRYPOINT ["java","-jar","app.jar"]
