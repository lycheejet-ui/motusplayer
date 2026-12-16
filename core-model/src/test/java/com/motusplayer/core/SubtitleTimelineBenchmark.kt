package com.motusplayer.core

import com.motusplayer.core.model.SubtitleTimeline
import java.lang.management.ManagementFactory
import kotlin.system.measureNanoTime

/** Standalone JVM microbenchmark; not an Android playback or frame-time benchmark. */
object SubtitleTimelineBenchmark {
    @Volatile private var sink = 0

    @JvmStatic
    fun main(args: Array<String>) {
        val bean = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        bean.isThreadAllocatedMemoryEnabled = true
        println("runtime=${System.getProperty("java.runtime.version")} os=${System.getProperty("os.name")} arch=${System.getProperty("os.arch")}")
        println("format,cues,median_ms,p90_ms,allocated_bytes_per_call")
        for (count in listOf(1_000, 10_000)) {
            for (format in listOf("srt", "ass")) {
                val text = buildString {
                    repeat(count) { i ->
                        if (format == "srt") append("$i\n00:01:10,250 --> 00:01:12,500\nCue $i\n\n")
                        else append("Dialogue: 0,0:01:10.25,0:01:12.50,Default,,0,0,0,,Cue $i\n")
                    }
                }
                repeat(20) { sink = SubtitleTimeline.shift(text, format, 500L).hashCode() }
                val allocations = bean.getThreadAllocatedBytes(Thread.currentThread().id)
                val samples = LongArray(31) {
                    measureNanoTime { sink = SubtitleTimeline.shift(text, format, 500L).hashCode() }
                }.sorted()
                val bytes = (bean.getThreadAllocatedBytes(Thread.currentThread().id) - allocations) / samples.size
                println("$format,$count,${samples[15] / 1e6},${samples[27] / 1e6},$bytes")
            }
        }
    }
}
