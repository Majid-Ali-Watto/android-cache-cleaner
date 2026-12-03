FROM reactnativecommunity/react-native-android:latest

WORKDIR /project
COPY . .

RUN apt-get update && apt-get install -y unzip && rm -rf /var/lib/apt/lists/*
RUN unzip -q gradle-8.2-bin.zip -d /opt
RUN /opt/gradle-8.2/bin/gradle --no-daemon --console=plain assembleDebug
