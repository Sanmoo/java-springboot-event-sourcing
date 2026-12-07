# Development environment the Software Factory builds for the Works of this repository (not a production image).
# Eclipse Temurin 25 JDK on Ubuntu (glibc) for ./gradlew (the wrapper downloads Gradle itself), plus the Environment contract:
# git, gh, the docker CLI and daemon (Testcontainers pulls its images by tag at test time), sshd, python3, bash and the CA bundle.
FROM eclipse-temurin:25-jdk

RUN apt-get update \
 && apt-get install -y --no-install-recommends \
      bash ca-certificates docker.io gh git openssh-server python3 \
 && rm -rf /var/lib/apt/lists/*

# The Factory gives every command a fixed PATH without /opt/java/openjdk/bin, so the JDK tools are linked into /usr/local/bin.
RUN ln -s /opt/java/openjdk/bin/* /usr/local/bin/
