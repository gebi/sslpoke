VERSION ?= $(shell git describe --tags --always --dirty | sed 's/^v//')
SOURCE_DATE_EPOCH ?= $(shell git log -1 --format=%ct)
JAVA ?= java

all: build/sslpoke.jar

build/sslpoke.jar: SSLPoke.java
	rm -rf build
	mkdir -p build/classes
	javac --release 8 -Xlint:all,-options -Werror -encoding UTF-8 -d build/classes $<
	printf 'Main-Class: SSLPoke\nImplementation-Title: sslpoke\nImplementation-Version: %s\n' '$(VERSION)' > build/MANIFEST.MF
	jar --create --file $@ --manifest build/MANIFEST.MF \
		--date $(shell date -u -d @$(SOURCE_DATE_EPOCH) +%Y-%m-%dT%H:%M:%SZ) -C build/classes .

dist: build/sslpoke.jar
	rm -rf dist
	mkdir dist
	cp build/sslpoke.jar dist/sslpoke-$(VERSION).jar
	cp SSLPoke.java dist/
	cd dist && sha256sum sslpoke-$(VERSION).jar SSLPoke.java > checksums.txt

test: build/sslpoke.jar
	JAVA=$(JAVA) test/integration.sh build/sslpoke.jar

clean:
	rm -rf build dist

.PHONY: all dist test clean
