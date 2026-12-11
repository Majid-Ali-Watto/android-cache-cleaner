IMAGE := android-cache-cleaner-builder
CONTAINER := android-cache-cleaner-extract
APK_SOURCE := /project/app/build/outputs/apk/debug/app-debug.apk
APK_OUTPUT := android-cache-cleaner.apk
RELEASE_APK_SOURCE := /project/app/build/outputs/apk/release/app-release.apk
RELEASE_APK_OUTPUT := android-cache-cleaner-release.apk

# The release key lives outside the repo. Back this folder up: without it you can't
# ship updates that install over the existing app.
KEYSTORE_DIR ?= $(HOME)/.android-cache-cleaner
KEYSTORE := $(KEYSTORE_DIR)/release.jks
KEYSTORE_PROPS := $(KEYSTORE_DIR)/keystore.properties
KEY_ALIAS := android-cache-cleaner
KEYTOOL_IMAGE ?= eclipse-temurin:21-jdk

DOCKER := $(shell docker info >/dev/null 2>&1 && echo docker || echo 'sudo docker')

.PHONY: help build apk release keystore clean docker-status

help:
	@echo "Available targets:"
	@echo "  make docker-status  Check Docker"
	@echo "  make build          Build the Docker image and debug APK"
	@echo "  make apk            Extract android-cache-cleaner.apk from the image"
	@echo "  make keystore       Create the release signing key (once) in $(KEYSTORE_DIR)"
	@echo "  make release        Build the signed, shareable $(RELEASE_APK_OUTPUT)"
	@echo "  make clean          Remove APKs, container, and Docker images"

docker-status:
	@output=$$(docker info 2>&1); status=$$?; \
	if [ $$status -eq 0 ]; then \
		echo "Docker is running and accessible"; \
	elif sudo -n docker info >/dev/null 2>&1; then \
		echo "Docker is running and accessible through sudo"; \
	elif echo "$$output" | grep -qi "permission denied.*docker.sock"; then \
		echo "Docker needs sudo until you log out and back in" >&2; \
		exit 0; \
	else \
		echo "Docker daemon is unavailable or not running" >&2; \
		exit 1; \
	fi

build: docker-status
	$(DOCKER) build --target debug -t $(IMAGE) .
	$(DOCKER) create --name $(CONTAINER) $(IMAGE)
	$(DOCKER) cp $(CONTAINER):$(APK_SOURCE) ./$(APK_OUTPUT)
	$(DOCKER) rm $(CONTAINER)

apk: build

# Creates the release key once. The password is random and stored next to the key,
# readable only by you; it is passed to keytool through an environment variable.
keystore: docker-status
	@if [ -f "$(KEYSTORE)" ]; then \
		echo "Release key already exists: $(KEYSTORE)"; \
		exit 0; \
	fi; \
	mkdir -p "$(KEYSTORE_DIR)" && chmod 700 "$(KEYSTORE_DIR)" && \
	password=$$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 32) && \
	$(DOCKER) run --rm --user "$$(id -u):$$(id -g)" -e KEY_PASSWORD="$$password" \
		-v "$(KEYSTORE_DIR):/keys" $(KEYTOOL_IMAGE) \
		keytool -genkeypair -keystore /keys/release.jks -storetype PKCS12 \
		-alias $(KEY_ALIAS) -keyalg RSA -keysize 4096 -validity 10000 \
		-storepass:env KEY_PASSWORD -keypass:env KEY_PASSWORD \
		-dname "CN=Android Cache Cleaner, O=majidev" && \
	printf 'storeFile=release.jks\nstorePassword=%s\nkeyAlias=%s\nkeyPassword=%s\n' \
		"$$password" "$(KEY_ALIAS)" "$$password" > "$(KEYSTORE_PROPS)" && \
	chmod 600 "$(KEYSTORE)" "$(KEYSTORE_PROPS)" && \
	echo "Created release key in $(KEYSTORE_DIR). Back up this folder; losing it means users must uninstall to update."

# The key reaches Gradle as BuildKit secrets, so it is never part of the build context
# or any image layer.
release: docker-status
	@if [ ! -f "$(KEYSTORE)" ] || [ ! -f "$(KEYSTORE_PROPS)" ]; then \
		echo "No release key found in $(KEYSTORE_DIR). Run: make keystore" >&2; \
		exit 1; \
	fi
	$(DOCKER) build --target release \
		--secret id=keystore,src="$(KEYSTORE)" \
		--secret id=keystore_properties,src="$(KEYSTORE_PROPS)" \
		-t $(IMAGE):release .
	$(DOCKER) create --name $(CONTAINER) $(IMAGE):release
	$(DOCKER) cp $(CONTAINER):$(RELEASE_APK_SOURCE) ./$(RELEASE_APK_OUTPUT)
	$(DOCKER) rm $(CONTAINER)
	@echo "Signed APK: $(RELEASE_APK_OUTPUT)"

clean:
	-$(DOCKER) rm -f $(CONTAINER)
	-$(DOCKER) rmi -f $(IMAGE) $(IMAGE):release
	-rm -f $(APK_OUTPUT) $(RELEASE_APK_OUTPUT)
