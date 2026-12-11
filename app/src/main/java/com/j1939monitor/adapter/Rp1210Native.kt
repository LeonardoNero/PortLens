package com.j1939monitor.adapter

/** JNI calls into nexiq_bridge.c. Call only from the adapter's own thread. */
object Rp1210Native {
    external fun load(lib: String): Int
    external fun setDataPath(path: String): Int
    external fun connect(mac: String, protocol: String): Int
    external fun command(cmd: Int, client: Int, data: ByteArray?): Int
    external fun readBatch(client: Int, out: ByteArray): Int
    external fun send(client: Int, msg: ByteArray): Int
    external fun hardwareStatus(client: Int): ByteArray?
    external fun versions(client: Int): String?
    external fun errorText(code: Int): String
    external fun disconnect(client: Int): Int

    const val CMD_ALL_FILTERS_PASS = 3
    const val CMD_PROTECT_ADDRESS = 19
    const val CMD_RELEASE_ADDRESS = 31
}
