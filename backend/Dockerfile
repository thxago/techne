FROM eclipse-temurin:21.0.13.1_2-jdk-noble@sha256:94b1944cddd1829ecf6adec6f7b0dd9eb8727320d91309cf053ee9429baf5630 AS build

WORKDIR /build
COPY --chmod=0755 mvnw ./
COPY .mvn/ .mvn/
COPY pom.xml ./
COPY academico/pom.xml academico/
COPY auditoria/pom.xml auditoria/
COPY app/pom.xml app/
COPY academico/src/ academico/src/
COPY auditoria/src/ auditoria/src/
COPY app/src/ app/src/
RUN --mount=type=cache,target=/root/.m2,sharing=locked ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21.0.13.1_2-jre-noble@sha256:24993b031606539deb2743c4623a63285995177fcabbf8f99378a241dddab5f7

WORKDIR /app
COPY --from=build /build/app/target/matriculas.jar ./
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "matriculas.jar"]
