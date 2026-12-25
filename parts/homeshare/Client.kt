// v2026.12.25
package com.hierynomus.smbj

import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.Share
import java.io.Closeable
import java.util.concurrent.TimeUnit
import kue.parts.smb.Put
import kue.parts.smb.Talk

class SmbConfig internal constructor(internal val wait: Int, internal val quiet: Int) {
    class Builder internal constructor() {
        private var wait = 15_000
        private var quiet = 60_000

        fun withTimeout(count: Long, of: TimeUnit): Builder = apply { wait = of.toMillis(count).toInt() }

        fun withSoTimeout(count: Long, of: TimeUnit): Builder = apply { quiet = of.toMillis(count).toInt() }

        fun withSecurityProvider(by: Any): Builder = this

        fun build(): SmbConfig = SmbConfig(wait, quiet)
    }

    companion object {
        fun builder(): Builder = Builder()
    }
}

class SMBClient(private val how: SmbConfig = SmbConfig.builder().build()) : Closeable {
    fun connect(host: String): Connection = connect(host.substringBeforeLast(':', host), port(host))

    private fun port(host: String) =
        if (host.count { it == ':' } == 1) host.substringAfter(':').toIntOrNull() ?: 445 else 445

    fun connect(host: String, port: Int): Connection = Connection(Talk(host, port, how.wait, how.quiet))

    override fun close() {}
}

class Connection internal constructor(private val talk: Talk) : Closeable {
    fun authenticate(who: AuthenticationContext): Session {
        talk.signIn(who.username, who.password.concatToString(), who.domain.orEmpty())
        return Session(talk)
    }

    override fun close() = talk.close()
}

class Session internal constructor(private val talk: Talk) : Closeable {
    fun connectShare(name: String): Share = DiskShare(talk, talk.tree(name))

    override fun close() {}
}

internal fun leave(talk: Talk, tree: Int) {
    talk.ask(Talk.LEAVE, Put().s(4).s(0).bytes(), tree)
}
