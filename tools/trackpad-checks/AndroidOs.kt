package android.os

object SystemClock {
    fun uptimeMillis() = Handler.now
}

class Looper {
    companion object {
        fun getMainLooper() = Looper()
    }
}

class Handler(looper: Looper) {
    fun postDelayed(action: Runnable, delay: Long): Boolean {
        pending[action] = now + delay
        return true
    }

    fun removeCallbacks(action: Runnable) {
        pending.remove(action)
    }

    companion object {
        var now = 0L
            private set
        private val pending = linkedMapOf<Runnable, Long>()

        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = pending.minByOrNull { it.value } ?: break
                if (next.value > end) break
                now = next.value
                pending.remove(next.key)
                next.key.run()
            }
            now = end
        }

        fun clear() {
            pending.clear()
            now = 0
        }
    }
}
