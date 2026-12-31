package dev.packetsk.packet;

public final class PacketException extends RuntimeException {
    public PacketException(String message) {
        super(message, null, false, false);
    }
}
