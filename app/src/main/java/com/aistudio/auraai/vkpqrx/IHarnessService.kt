package Shabaz.aura.ai

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException

interface IHarnessService : android.os.IInterface {
    override fun asBinder(): android.os.IBinder
    fun exit()
    fun exec(cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String?
    fun spawnDetached(cmd: Array<String>, env: Array<String>?, dir: String?, logPath: String): Int
    fun isProcessAlive(pid: Int): Boolean
    fun killProcess(pid: Int): Boolean
    fun cancelActive(): Int
    fun activeCommandCount(): Int
    fun getUid(): Int
    fun rootList(path: String, offset: Int): String?
    fun rootRead(path: String): String?
    fun rootWrite(path: String, expectedHash: String?, text: String?): String?
    fun resumeCommands()
    fun killTrackedProcess(pid: Int, logPath: String): Boolean
    fun registerCommand(): String?
    fun execRegistered(id: String?, cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String?
    fun cancelCommand(id: String?)

    abstract class Stub : Binder(), IHarnessService {
        override fun asBinder(): IBinder = this
        override fun exit() { throw UnsupportedOperationException() }
        override fun exec(cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String? { throw UnsupportedOperationException() }
        override fun spawnDetached(cmd: Array<String>, env: Array<String>?, dir: String?, logPath: String): Int { throw UnsupportedOperationException() }
        override fun isProcessAlive(pid: Int): Boolean { throw UnsupportedOperationException() }
        override fun killProcess(pid: Int): Boolean { throw UnsupportedOperationException() }
        override fun cancelActive(): Int { throw UnsupportedOperationException() }
        override fun activeCommandCount(): Int { throw UnsupportedOperationException() }
        override fun getUid(): Int { throw UnsupportedOperationException() }
        override fun rootList(path: String, offset: Int): String? { throw UnsupportedOperationException() }
        override fun rootRead(path: String): String? { throw UnsupportedOperationException() }
        override fun rootWrite(path: String, expectedHash: String?, text: String?): String? { throw UnsupportedOperationException() }
        override fun resumeCommands() { throw UnsupportedOperationException() }
        override fun killTrackedProcess(pid: Int, logPath: String): Boolean { throw UnsupportedOperationException() }
        override fun registerCommand(): String? { throw UnsupportedOperationException() }
        override fun execRegistered(id: String?, cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String? { throw UnsupportedOperationException() }
        override fun cancelCommand(id: String?) { throw UnsupportedOperationException() }

        companion object {
            const val DESCRIPTOR = "Shabaz.aura.ai.IHarnessService"
            @JvmStatic
            fun asInterface(obj: IBinder?): IHarnessService? {
                if (obj == null) return null
                val iin = obj.queryLocalInterface(DESCRIPTOR)
                if (iin is IHarnessService) return iin
                return Proxy(obj)
            }
        }

        private class Proxy(private val remote: IBinder) : IHarnessService {
            override fun asBinder(): IBinder = remote
            override fun exit() = transact(1)
            override fun exec(cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String? = null
            override fun spawnDetached(cmd: Array<String>, env: Array<String>?, dir: String?, logPath: String): Int = -1
            override fun isProcessAlive(pid: Int): Boolean = false
            override fun killProcess(pid: Int): Boolean = false
            override fun cancelActive(): Int = 0
            override fun activeCommandCount(): Int = 0
            override fun getUid(): Int = 0
            override fun rootList(path: String, offset: Int): String? = null
            override fun rootRead(path: String): String? = null
            override fun rootWrite(path: String, expectedHash: String?, text: String?): String? = null
            override fun resumeCommands() {}
            override fun killTrackedProcess(pid: Int, logPath: String): Boolean = false
            override fun registerCommand(): String? = null
            override fun execRegistered(id: String?, cmd: Array<String>, env: Array<String>?, dir: String?, maxBytes: Int, timeoutMs: Int): String? = null
            override fun cancelCommand(id: String?) {}
            private fun transact(code: Int) {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try { remote.transact(code, data, reply, 0); reply.readException() } finally { data.recycle(); reply.recycle() }
            }
        }
    }
}