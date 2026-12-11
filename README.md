# sslpoke

Tool to test TLS connections from within a Java VM, including HTTP proxy support,
on Java application servers.

It connects with full certificate and hostname verification, using exactly the
trust configuration the JVM would use, and shows which trust store was used, how
many certificates it trusts and which certificate chain the server sent. That makes
it handy to check custom trust stores: is the file actually used, and are all
needed CAs found by the Java certificate machinery?

The initial version came from
https://confluence.atlassian.com/download/attachments/117455/SSLPoke.java;
fixed up and extended since.

The big difference to the original since 1.0.0: it no longer only says whether the
connection worked, it shows *why*. It prints the trust store the JVM really used,
the number of certificates it trusts and the certificate chain the server sent, and
warns when a configured trust store is silently ignored by the JVM because the file
is missing or unreadable.

## Install

Download `sslpoke-<version>.jar` (or the single source file `SSLPoke.java`) and
`checksums.txt` from the [releases](https://github.com/gebi/sslpoke/releases).
It runs on Java 8 and newer and has no dependencies.

Verify the download and that it was built by this repository's release workflow
from the tagged source:
```
% sha256sum -c --ignore-missing checksums.txt
% gh attestation verify sslpoke-<version>.jar -R gebi/sslpoke
```
`gh attestation verify` prints nothing on success: exit code 0 means verified.
Add `--format json` to see the attested details (source tag and workflow).

## Usage

```
% java -jar sslpoke.jar github.com 443
Java:          25.0.4-ea (/usr/lib/jvm/java-25-openjdk-amd64)
Trust store:   /usr/lib/jvm/java-25-openjdk-amd64/lib/security/cacerts (type pkcs12)
Trusted certs: 127
Protocol:      TLSv1.3
Cipher suite:  TLS_AES_128_GCM_SHA256
Server certificate chain:
 0 subject: CN=github.com
   issuer:  CN=Sectigo Public Server Authentication CA DV E36, O=Sectigo Limited, C=GB
   expires: Thu Jan 28 00:59:59 CET 2027
   sha256:  7D:C4:D8:5C:F1:E3:10:97:12:25:BC:9A:92:57:67:90:43:A2:43:D7:0A:3C:C2:A9:1C:C5:D3:89:89:2C:27:76
 1 subject: CN=Sectigo Public Server Authentication CA DV E36, O=Sectigo Limited, C=GB
   ...
Successfully connected
```

On Java 11 and newer the source file runs directly, without compiling:
```
% java SSLPoke.java github.com 443
```

Run it with the JVM and the options of the application you are debugging, e.g.
with a special trust store:
```
% java -Djavax.net.ssl.trustStore=your_truststore.p12 -Djavax.net.ssl.trustStorePassword=changeit \
    -jar sslpoke.jar internal.example.com 443
```

If the trust store file does not exist or is not readable, the JVM silently falls
back to its default trust store. sslpoke warns about that:
```
WARNING:       trust store your_truststore.p12 is not a readable file and is not used
```

Through an HTTP proxy (HTTP/1.1 CONNECT is used to tunnel the data):
```
% java -Dhttps.proxyHost=your.proxy.host -Dhttps.proxyPort=8080 -jar sslpoke.jar github.com 443
Using proxy: your.proxy.host:8080
...
Successfully connected
```

For the full handshake details add `-Djavax.net.debug=ssl:handshake`.

Exit codes: 0 connected and verified, 1 connection or verification failed,
2 usage error. Connect and read timeout is 10 seconds.

## Errors seen from sslpoke

On failure sslpoke prints the Java exception with its stack trace and exits with 1.
The examples show only the first line of the exception; the exact wording varies
between Java versions.

Host not reachable, e.g. because you forgot the proxy:
```
java.net.SocketTimeoutException: Connect timed out
```

Server certificate not issued by a CA in the trust store:
```
javax.net.ssl.SSLHandshakeException: PKIX path building failed: sun.security.provider.certpath.SunCertPathBuilderException: unable to find valid certification path to requested target
```

Certificate valid, but not for the name you connected to:
```
javax.net.ssl.SSLHandshakeException: No subject alternative DNS name matching bad.example.com found.
```

## Build

Needs a JDK 17 or newer (the jar targets Java 8), `make` and git.
```
% make            # build/sslpoke.jar
% make test       # integration test against a local TLS server and proxy, needs openssl and python3
% make dist       # dist/ with the release files and checksums.txt
```

The build is reproducible: the same commit built with the same JDK gives
byte-identical files. Releases are built with Temurin 21 by the GitHub workflow.

## Release

Push a tag like `v1.0.0`. The release workflow builds and tests the jar, attests
its build provenance and creates a draft release, which is published by hand.
