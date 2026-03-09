package de.florian_breuer.qpeer.api

data class IncomingMessage(
    val fromPeerId: String,
    val data: ByteArray,
    val receivedAt: Long = System.currentTimeMillis(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IncomingMessage) return false
        return fromPeerId == other.fromPeerId &&
            data.contentEquals(other.data) &&
            receivedAt == other.receivedAt
    }

    override fun hashCode(): Int {
        var result = fromPeerId.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + receivedAt.hashCode()
        return result
    }
}
