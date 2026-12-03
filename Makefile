IMAGE := cache-cleaner-builder
CONTAINER := temp-extractor
APK_SOURCE := /project/app/build/outputs/apk/debug/app-debug.apk
APK_OUTPUT := MyCacheCleaner.apk

DOCKER := $(shell docker info >/dev/null 2>&1 && echo docker || echo 'sudo docker')

.PHONY: help build apk clean docker-status

help:
	@echo "Available targets:"
	@echo "  make docker-status  Check Docker"
	@echo "  make build          Build the Docker image and debug APK"
	@echo "  make apk            Extract MyCacheCleaner.apk from the image"
	@echo "  make clean          Remove APK, container, and Docker image"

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
	$(DOCKER) build -t $(IMAGE) .
	$(DOCKER) create --name $(CONTAINER) $(IMAGE)
	$(DOCKER) cp $(CONTAINER):$(APK_SOURCE) ./$(APK_OUTPUT)
	$(DOCKER) rm $(CONTAINER)

apk: build

clean:
	-$(DOCKER) rm -f $(CONTAINER)
	-$(DOCKER) rmi -f $(IMAGE)
	-rm -f $(APK_OUTPUT)
