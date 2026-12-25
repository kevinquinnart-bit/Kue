// v2026.12.25
package kue.parts.sounds

import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlinx.cinterop.COpaquePointerVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.AudioToolbox.AudioConverterRefVar
import platform.AudioToolbox.AudioConverterSetProperty
import platform.AudioToolbox.ExtAudioFileCreateWithURL
import platform.AudioToolbox.ExtAudioFileDispose
import platform.AudioToolbox.ExtAudioFileGetProperty
import platform.AudioToolbox.ExtAudioFileRef
import platform.AudioToolbox.ExtAudioFileRefVar
import platform.AudioToolbox.ExtAudioFileSetProperty
import platform.AudioToolbox.ExtAudioFileWrite
import platform.AudioToolbox.kAudioConverterEncodeBitRate
import platform.AudioToolbox.kAudioFileFlags_EraseFile
import platform.AudioToolbox.kAudioFileM4AType
import platform.AudioToolbox.kExtAudioFileProperty_AudioConverter
import platform.AudioToolbox.kExtAudioFileProperty_ClientDataFormat
import platform.AudioToolbox.kExtAudioFileProperty_ConverterConfig
import platform.CoreAudioTypes.AudioBufferList
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.kAudioFormatFlagIsPacked
import platform.CoreAudioTypes.kAudioFormatFlagIsSignedInteger
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreAudioTypes.kAudioFormatMPEG4AAC
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFURLRef
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL

/** Writes sound as an AAC in an M4A file, at [bits] a second, or as many as the iPhone thinks right when that is 0. */
internal class Encoder(to: File, rate: Int, bits: Int) : Closeable {
    private var ext: ExtAudioFileRef? = null

    private fun check(said: Int, what: String) {
        if (said != 0) throw IOException("$what: $said")
    }

    init {
        to.delete()
        memScoped {
            val made = alloc<AudioStreamBasicDescription>()
            made.mSampleRate = rate.toDouble()
            made.mFormatID = kAudioFormatMPEG4AAC
            made.mFormatFlags = 0u
            made.mBytesPerPacket = 0u
            made.mFramesPerPacket = 1024u
            made.mBytesPerFrame = 0u
            made.mChannelsPerFrame = 2u
            made.mBitsPerChannel = 0u
            made.mReserved = 0u
            val url = CFBridgingRetain(NSURL.fileURLWithPath(to.path))
            val e = alloc<ExtAudioFileRefVar>()
            @Suppress("UNCHECKED_CAST")
            val said =
                ExtAudioFileCreateWithURL(
                    url as CFURLRef?,
                    kAudioFileM4AType,
                    made.ptr,
                    null,
                    kAudioFileFlags_EraseFile,
                    e.ptr,
                )
            CFRelease(url)
            check(said, "the copy couldn't be begun")
            ext = e.value
            val plain = alloc<AudioStreamBasicDescription>()
            plain.mSampleRate = rate.toDouble()
            plain.mFormatID = kAudioFormatLinearPCM
            plain.mFormatFlags = kAudioFormatFlagIsSignedInteger or kAudioFormatFlagIsPacked
            plain.mBytesPerPacket = 4u
            plain.mFramesPerPacket = 1u
            plain.mBytesPerFrame = 4u
            plain.mChannelsPerFrame = 2u
            plain.mBitsPerChannel = 16u
            plain.mReserved = 0u
            check(
                ExtAudioFileSetProperty(
                    ext,
                    kExtAudioFileProperty_ClientDataFormat,
                    sizeOf<AudioStreamBasicDescription>().convert(),
                    plain.ptr,
                ),
                "the copy couldn't be readied",
            )
            if (bits > 0) {
                val by = alloc<AudioConverterRefVar>()
                val size = alloc<UIntVar>()
                size.value = sizeOf<AudioConverterRefVar>().convert()
                if (ExtAudioFileGetProperty(ext, kExtAudioFileProperty_AudioConverter, size.ptr, by.ptr) == 0) {
                    val want = alloc<UIntVar>()
                    want.value = bits.toUInt()
                    AudioConverterSetProperty(
                        by.value,
                        kAudioConverterEncodeBitRate,
                        sizeOf<UIntVar>().convert(),
                        want.ptr,
                    )
                    // Tells the file that its converter has been changed.
                    val none = alloc<COpaquePointerVar>()
                    none.value = null
                    ExtAudioFileSetProperty(
                        ext,
                        kExtAudioFileProperty_ConverterConfig,
                        sizeOf<COpaquePointerVar>().convert(),
                        none.ptr,
                    )
                }
            }
        }
    }

    /** Four bytes to a frame: left and right. */
    fun write(from: ByteArray, frames: Int) = memScoped {
        val list = alloc<AudioBufferList>()
        from.usePinned { p ->
            list.mNumberBuffers = 1u
            list.mBuffers[0].mNumberChannels = 2u
            list.mBuffers[0].mDataByteSize = (frames * 4).toUInt()
            list.mBuffers[0].mData = p.addressOf(0)
            check(ExtAudioFileWrite(ext, frames.toUInt(), list.ptr), "the copy couldn't be written")
        }
    }

    override fun close() {
        ext?.let { ExtAudioFileDispose(it) }
        ext = null
    }
}
