"""Tiny RCON client used for local smoke tests.

Usage: python tools/rcon.py <port> <password> <command> [<command> ...]
"""
import socket
import struct
import sys
import time


def pack(req_id, pkt_type, body):
    payload = struct.pack("<ii", req_id, pkt_type) + body.encode("utf-8") + b"\x00\x00"
    return struct.pack("<i", len(payload)) + payload


def recv_exact(sock, n):
    data = b""
    while len(data) < n:
        chunk = sock.recv(n - len(data))
        if not chunk:
            raise ConnectionError("socket closed")
        data += chunk
    return data


def recv_packet(sock):
    length = struct.unpack("<i", recv_exact(sock, 4))[0]
    data = recv_exact(sock, length)
    req_id, pkt_type = struct.unpack("<ii", data[:8])
    body = data[8:-2].decode("utf-8", errors="replace")
    return req_id, pkt_type, body


def main():
    port = int(sys.argv[1])
    password = sys.argv[2]
    commands = sys.argv[3:]
    sock = socket.create_connection(("127.0.0.1", port), timeout=10)
    sock.sendall(pack(1, 3, password))
    req_id, pkt_type, _ = recv_packet(sock)
    if req_id == -1:
        print("AUTH FAILED")
        return 2
    for i, cmd in enumerate(commands, start=2):
        sock.sendall(pack(i, 2, cmd))
        try:
            sock.settimeout(120)
            while True:
                rid, ptype, body = recv_packet(sock)
                if rid == i or ptype == 0:
                    print(body)
                    break
        except socket.timeout:
            print("TIMEOUT waiting for:", cmd)
            return 3
        time.sleep(0.2)
    sock.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
