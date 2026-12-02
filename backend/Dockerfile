FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN groupadd --system crm && useradd --system --gid crm --shell /usr/sbin/nologin crm \
    && install -d -o crm -g crm /app /data/crm-files /var/log/crm
COPY --from=build --chown=crm:crm /build/target/crm-backend.jar /app/crm-backend.jar
USER crm
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/crm-backend.jar"]
