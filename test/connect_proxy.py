#!/usr/bin/env python3
"""Minimal HTTP CONNECT proxy for the integration test.

Strict on purpose: rejects requests whose header lines are not terminated by CRLF.
Usage: connect_proxy.py <listen_port>
"""
import socket
import sys
import threading


def pipe(src, dst):
    try:
        while data := src.recv(65536):
            dst.sendall(data)
    except OSError:
        pass
    finally:
        dst.close()


def handle(client):
    header = b""
    while b"\r\n\r\n" not in header and b"\n\n" not in header:
        chunk = client.recv(1)
        if not chunk:
            client.close()
            return
        header += chunk
    lines = header.split(b"\r\n")
    request = lines[0].split(b" ")
    if any(b"\n" in line for line in lines) or len(request) != 3 or request[0] != b"CONNECT":
        client.sendall(b"HTTP/1.1 400 Bad Request\r\n\r\n")
        client.close()
        return
    host, port = request[1].rsplit(b":", 1)
    upstream = socket.create_connection((host.decode(), int(port)))
    client.sendall(b"HTTP/1.1 200 Connection established\r\n\r\n")
    threading.Thread(target=pipe, args=(client, upstream), daemon=True).start()
    pipe(upstream, client)


def main():
    srv = socket.create_server(("127.0.0.1", int(sys.argv[1])))
    while True:
        client, _ = srv.accept()
        threading.Thread(target=handle, args=(client,), daemon=True).start()


if __name__ == "__main__":
    main()
