# Test image for deploy/install.sh: Debian 13 with Amazon Corretto 25 and a systemctl stub (no systemd in Docker).
FROM debian:13
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates gnupg python3 procps util-linux \
    && curl -fsSL https://apt.corretto.aws/corretto.key | gpg --dearmor -o /usr/share/keyrings/corretto-keyring.gpg \
    && echo "deb [signed-by=/usr/share/keyrings/corretto-keyring.gpg] https://apt.corretto.aws stable main" > /etc/apt/sources.list.d/corretto.list \
    && apt-get update \
    && apt-get install -y --no-install-recommends java-25-amazon-corretto-jdk \
    && rm -rf /var/lib/apt/lists/*
COPY systemctl /usr/local/bin/systemctl
RUN chmod 0755 /usr/local/bin/systemctl && mkdir -p /run/systemd/system
