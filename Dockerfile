# syntax=docker/dockerfile:1
FROM reactnativecommunity/react-native-android:latest AS base

WORKDIR /project
COPY . .

RUN apt-get update && apt-get install -y unzip && rm -rf /var/lib/apt/lists/*
RUN unzip -q gradle-8.2-bin.zip -d /opt

FROM base AS debug
RUN /opt/gradle-8.2/bin/gradle --no-daemon --console=plain assembleDebug

# The keystore is mounted only for this step as a BuildKit secret, so it is never
# stored in an image layer.
FROM base AS release
RUN --mount=type=secret,id=keystore,target=/run/secrets/release.jks \
    --mount=type=secret,id=keystore_properties,target=/run/secrets/keystore.properties \
    ACC_KEYSTORE_PROPERTIES=/run/secrets/keystore.properties \
    /opt/gradle-8.2/bin/gradle --no-daemon --console=plain assembleRelease && \
    test -f app/build/outputs/apk/release/app-release.apk
