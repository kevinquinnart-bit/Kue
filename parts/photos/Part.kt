// v2026.12.31
package kue.parts

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Size
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.cinterop.useContents
import kue.base.Doors
import kue.base.Films
import kue.base.Permissions
import kue.base.Phone
import kue.base.nowMillis
import kue.base.outputStream
import kue.base.readText
import kue.base.synchronized
import kue.base.writeText
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSArray
import platform.Foundation.NSDate
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.valueForKey
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAsset
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAssetCollection
import platform.Photos.PHAssetCollectionChangeRequest
import platform.Photos.PHAssetCollectionSubtypeAny
import platform.Photos.PHAssetCollectionTypeAlbum
import platform.Photos.PHAssetCreationRequest
import platform.Photos.PHAssetMediaSubtypePhotoScreenshot
import platform.Photos.PHAssetMediaTypeImage
import platform.Photos.PHAssetMediaTypeVideo
import platform.Photos.PHAssetResource
import platform.Photos.PHAssetResourceCreationOptions
import platform.Photos.PHAssetResourceManager
import platform.Photos.PHAssetResourceRequestOptions
import platform.Photos.PHAssetResourceTypeFullSizePhoto
import platform.Photos.PHAssetResourceTypeFullSizeVideo
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAssetResourceTypeVideo
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusDenied
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAuthorizationStatusRestricted
import platform.Photos.PHFetchOptions
import platform.Photos.PHImageContentModeAspectFill
import platform.Photos.PHImageContentModeAspectFit
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.Photos.PHImageRequestOptionsDeliveryModeFastFormat
import platform.Photos.PHImageRequestOptionsResizeModeExact
import platform.Photos.PHImageRequestOptionsResizeModeFast
import platform.Photos.PHPhotoLibrary
import platform.Photos.PHVideoRequestOptions
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait

/** The iPhone's photos and videos, each by a number of its own that stays the same. */
object PhotoShelf {
    private val ids = HashMap<Long, String>()

    /** What an iPhone only says slowly about each photo, kept once it has been said: its name and its size. */
    private val known = HashMap<String, Pair<String, Long>>()
    private var asked = false
    private val file by lazy { File(Phone.app.filesDir, "photo-names.txt") }

    private fun state() = PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite)

    val all: Boolean
        get() = state() == PHAuthorizationStatusAuthorized

    val some: Boolean
        get() = state() == PHAuthorizationStatusLimited

    val refused: Boolean
        get() = state().let { it == PHAuthorizationStatusDenied || it == PHAuthorizationStatusRestricted }

    fun ask(done: () -> Unit) =
        PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { _ -> Phone.onMain(done) }

    /** The same word always gives the same number. */
    fun number(word: String): Long {
        var n = -3750763034362895579L
        for (c in word) n = (n xor c.code.toLong()) * 1099511628211L
        return n and Long.MAX_VALUE
    }

    fun asset(id: Long): PHAsset? {
        val word = synchronized(ids) { ids[id] } ?: return null
        return PHAsset.fetchAssetsWithLocalIdentifiers(listOf(word), null).firstObject as? PHAsset
    }

    fun id(uri: Uri): Long? = uri.lastPathSegment?.toLongOrNull()

    fun video(uri: Uri): Boolean = "/video/" in uri.toString()

    private fun load() {
        if (asked) return
        asked = true
        runCatching {
            for (line in file.readText().lineSequence()) {
                val (word, size, name) = line.split('\t', limit = 3).takeIf { it.size == 3 } ?: continue
                known[word] = name to (size.toLongOrNull() ?: 0L)
            }
        }
    }

    private fun save() {
        runCatching {
            file.writeText(known.entries.joinToString("\n") { (k, v) -> k + "\t" + v.second + "\t" + v.first })
        }
    }

    /** The piece of a photo that is what the person sees: as edited when it has been, else as taken. */
    fun piece(of: PHAsset): PHAssetResource? {
        val pieces = PHAssetResource.assetResourcesForAsset(of).filterIsInstance<PHAssetResource>()
        val kinds =
            if (of.mediaType == PHAssetMediaTypeVideo)
                listOf(PHAssetResourceTypeFullSizeVideo, PHAssetResourceTypeVideo)
            else listOf(PHAssetResourceTypeFullSizePhoto, PHAssetResourceTypePhoto)
        for (k in kinds) pieces
            .firstOrNull { it.type == k }
            ?.let {
                return it
            }
        return pieces.firstOrNull()
    }

    private fun told(of: PHAsset): Pair<String, Long> {
        val word = of.localIdentifier + "@" + (of.modificationDate?.timeIntervalSince1970?.toLong() ?: 0L)
        return known.getOrPut(word) {
            val seen = piece(of)
            val first =
                PHAssetResource.assetResourcesForAsset(of).filterIsInstance<PHAssetResource>().firstOrNull {
                    it.type == PHAssetResourceTypePhoto || it.type == PHAssetResourceTypeVideo
                }
            val size = (seen?.valueForKey("fileSize") as? NSNumber)?.longValue ?: 0L
            // An edited photo is kept under a plain name; the one it was taken with says more.
            val name = first?.originalFilename ?: seen?.originalFilename ?: "photo"
            val end = seen?.originalFilename?.substringAfterLast('.', "").orEmpty()
            (if (end.isEmpty()) name else name.substringBeforeLast('.') + "." + end) to size
        }
    }

    /** Each photo's first album, by the photo's own word. */
    private fun albums(): Map<String, Pair<String, String>> {
        val out = HashMap<String, Pair<String, String>>()
        val found =
            PHAssetCollection.fetchAssetCollectionsWithType(
                PHAssetCollectionTypeAlbum,
                PHAssetCollectionSubtypeAny,
                null,
            )
        for (i in 0uL until found.count) {
            val album = found.objectAtIndex(i) as PHAssetCollection
            val inside = PHAsset.fetchAssetsInAssetCollection(album, null)
            for (j in 0uL until inside.count) {
                val word = (inside.objectAtIndex(j) as PHAsset).localIdentifier
                if (word !in out) out[word] = album.localIdentifier to album.localizedTitle.orEmpty()
            }
        }
        return out
    }

    fun list(video: Boolean, columns: Array<String>): Cursor {
        val out = MatrixCursor(columns)
        if (!all && !some) return out
        val kind = if (video) PHAssetMediaTypeVideo else PHAssetMediaTypeImage
        val found = PHAsset.fetchAssetsWithMediaType(kind, PHFetchOptions())
        val albums = if (columns.any { it.startsWith("bucket") }) albums() else emptyMap()
        synchronized(known) {
            load()
            val before = known.size
            for (i in 0uL until found.count) {
                val a = found.objectAtIndex(i) as PHAsset
                val id = number(a.localIdentifier)
                synchronized(ids) { ids[id] = a.localIdentifier }
                val (name, size) = told(a)
                val shot = a.mediaSubtypes and PHAssetMediaSubtypePhotoScreenshot != 0uL
                val album = albums[a.localIdentifier]
                out.addRow(
                    Array(columns.size) { c ->
                        when (columns[c]) {
                            "_id" -> id
                            "_display_name" -> name
                            "mime_type" ->
                                MimeTypeMap.getSingleton()
                                    .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                                    ?: if (video) "video/quicktime" else "image/jpeg"
                            "_size" -> size
                            "width" -> a.pixelWidth.toLong()
                            "height" -> a.pixelHeight.toLong()
                            "duration" -> (a.duration * 1000).toLong()
                            "datetaken" -> a.creationDate?.let { (it.timeIntervalSince1970 * 1000).toLong() }
                            "date_modified" -> a.modificationDate?.timeIntervalSince1970?.toLong()
                            "date_added" -> a.creationDate?.timeIntervalSince1970?.toLong()
                            "bucket_id" -> album?.first ?: if (shot) "screenshots" else ""
                            "bucket_display_name" -> album?.second ?: if (shot) "Screenshots" else ""
                            "is_favorite" -> if (a.favorite) 1L else 0L
                            else -> null
                        }
                    }
                )
            }
            if (known.size != before) save()
        }
        return out
    }

    private fun <T> wait(work: ((T?) -> Unit) -> Unit): T? {
        val gate = dispatch_semaphore_create(0)
        var got: T? = null
        work {
            got = it
            dispatch_semaphore_signal(gate)
        }
        dispatch_semaphore_wait(gate, DISPATCH_TIME_FOREVER)
        return got
    }

    /**
     * The whole photo or video as a file of its own, fetched from iCloud first when the phone keeps only a small one.
     */
    fun whole(of: PHAsset): File {
        val piece = piece(of) ?: throw IOException("the phone doesn't have it")
        val to =
            File(Phone.app.cacheDir, "whole")
                .apply { mkdirs() }
                .let { File(it, "" + nowMillis() + "-" + number(of.localIdentifier)) }
        val how = PHAssetResourceRequestOptions().apply { networkAccessAllowed = true }
        val wrong =
            wait<String> { done ->
                PHAssetResourceManager.defaultManager().writeDataForAssetResource(
                    piece,
                    NSURL.fileURLWithPath(to.path),
                    how,
                ) { error ->
                    done(error?.localizedDescription)
                }
            }
        if (wrong != null) {
            to.delete()
            throw IOException(wrong)
        }
        return to
    }

    fun small(of: PHAsset, side: Size): Bitmap? {
        val how = PHImageRequestOptions()
        how.synchronous = true
        how.networkAccessAllowed = true
        how.deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
        how.resizeMode = PHImageRequestOptionsResizeModeFast
        var got: Bitmap? = null
        PHImageManager.defaultManager().requestImageForAsset(
            of,
            CGSizeMake(side.width.toDouble(), side.height.toDouble()),
            PHImageContentModeAspectFill,
            how,
        ) { image, _ ->
            got = image?.let { upright(it) }
        }
        return got
    }

    /**
     * A photo no larger than [most] on its longer side, the right way up. [far]: one kept only in iCloud may be fetched;
     * otherwise what the phone has of it will do.
     */
    fun fit(uri: Uri, most: Int, far: Boolean): Bitmap? {
        val of = id(uri)?.let(::asset) ?: return null
        val long = maxOf(of.pixelWidth, of.pixelHeight).toInt().coerceAtLeast(1)
        val side = minOf(most, long).toDouble()
        fun ask(how: PHImageRequestOptions): Bitmap? {
            var got: Bitmap? = null
            how.synchronous = true
            PHImageManager.defaultManager().requestImageForAsset(of, CGSizeMake(side, side), PHImageContentModeAspectFit, how) { image, _ ->
                got = image?.let { upright(it) }
            }
            return got
        }
        val whole = PHImageRequestOptions()
        whole.networkAccessAllowed = far
        whole.deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
        whole.resizeMode = PHImageRequestOptionsResizeModeExact
        return ask(whole) ?: ask(PHImageRequestOptions().apply { deliveryMode = PHImageRequestOptionsDeliveryModeFastFormat })
    }

    /** Where a photo was taken: how far north, and how far east. */
    fun place(uri: Uri): Pair<Double, Double>? =
        id(uri)?.let(::asset)?.location?.coordinate?.useContents { latitude to longitude }

    /** A picture the right way up: the iPhone keeps some on their side with a note to turn them. */
    private fun upright(image: platform.UIKit.UIImage): Bitmap? {
        val cg = image.CGImage ?: return null
        if (image.imageOrientation == platform.UIKit.UIImageOrientation.UIImageOrientationUp)
            return BitmapFactory.drawn(cg)
        val how = platform.UIKit.UIGraphicsImageRendererFormat().apply { scale = 1.0 }
        val drawn =
            platform.UIKit.UIGraphicsImageRenderer(image.size, how).imageWithActions { _ ->
                image.drawAtPoint(platform.CoreGraphics.CGPointMake(0.0, 0.0))
            }
        return drawn.CGImage?.let { BitmapFactory.drawn(it) }
    }

    /** A list as the iPhone's own kind of list. */
    @Suppress("CAST_NEVER_SUCCEEDS") private fun row(of: List<*>): NSArray = of as NSArray

    /** Asks for a change to the photos; the iPhone asks the person itself about anything taken away. */
    fun change(what: () -> Unit, done: (Boolean) -> Unit) =
        PHPhotoLibrary.sharedPhotoLibrary().performChanges(what) { yes, _ -> Phone.onMain { done(yes) } }

    fun delete(uris: List<Uri>, done: (Boolean) -> Unit) {
        val assets = uris.mapNotNull { id(it)?.let(::asset) }
        change({ PHAssetChangeRequest.deleteAssets(row(assets)) }, done)
    }

    fun favourite(uris: List<Uri>, on: Boolean, done: (Boolean) -> Unit) {
        val assets = uris.mapNotNull { id(it)?.let(::asset) }
        change({ for (a in assets) PHAssetChangeRequest.changeRequestForAsset(a).favorite = on }, done)
    }

    private fun album(name: String): PHAssetCollection? {
        fun find(): PHAssetCollection? {
            val found =
                PHAssetCollection.fetchAssetCollectionsWithType(
                    PHAssetCollectionTypeAlbum,
                    PHAssetCollectionSubtypeAny,
                    null,
                )
            for (i in 0uL until found.count) (found.objectAtIndex(i) as PHAssetCollection).let {
                if (it.localizedTitle == name) return it
            }
            return null
        }
        find()?.let {
            return it
        }
        wait<Boolean> { done ->
            PHPhotoLibrary.sharedPhotoLibrary().performChanges({
                PHAssetCollectionChangeRequest.creationRequestForAssetCollectionWithTitle(name)
            }) { yes, _ ->
                done(yes)
            }
        }
        return find()
    }

    /** Puts a file among the photos, in an album when one is named; its number there. */
    fun add(from: File, name: String, video: Boolean, taken: Long, album: String): Long {
        val inside = if (album.isEmpty()) null else album(album)
        var word: String? = null
        val wrong =
            wait<String> { done ->
                PHPhotoLibrary.sharedPhotoLibrary().performChanges({
                    val new = PHAssetCreationRequest.creationRequestForAsset()
                    val how = PHAssetResourceCreationOptions().apply { originalFilename = name }
                    new.addResourceWithType(
                        if (video) PHAssetResourceTypeVideo else PHAssetResourceTypePhoto,
                        NSURL.fileURLWithPath(from.path),
                        how,
                    )
                    if (taken > 0) new.creationDate = NSDate.dateWithTimeIntervalSince1970(taken / 1000.0)
                    val made = new.placeholderForCreatedAsset
                    word = made?.localIdentifier
                    if (inside != null && made != null)
                        PHAssetCollectionChangeRequest.changeRequestForAssetCollection(inside)
                            ?.addAssets(row(listOf(made)))
                }) { yes, error ->
                    done(if (yes) null else error?.localizedDescription ?: "the phone wouldn't take it")
                }
            }
        if (wrong != null) throw IOException(wrong)
        val id = number(word.orEmpty())
        synchronized(ids) { ids[id] = word.orEmpty() }
        return id
    }
}

/** A file that goes once it has been read. */
private class Once(private val file: File) : FileInputStream(file) {
    override fun close() {
        super.close()
        file.delete()
    }
}

/** The app's files as before, and the phone's photos by their addresses. */
class PhotoResolver : ContentResolver() {
    private class New(val file: File, val name: String, val video: Boolean, val taken: Long, val album: String) {
        var id = 0L
    }

    private val new = HashMap<String, New>()

    private fun mine(uri: Uri): Boolean = uri.scheme == "content" && uri.authority == "media"

    private fun asset(uri: Uri): PHAsset {
        val id = synchronized(new) { new[uri.toString()] }?.id ?: PhotoShelf.id(uri)
        return id?.let { PhotoShelf.asset(it) } ?: throw FileNotFoundException("not among the photos: $uri")
    }

    override fun openInputStream(uri: Uri): InputStream? =
        if (mine(uri)) Once(PhotoShelf.whole(asset(uri))) else super.openInputStream(uri)

    override fun openOutputStream(uri: Uri, mode: String): OutputStream? =
        synchronized(new) { new[uri.toString()] }?.file?.outputStream() ?: super.openOutputStream(uri, mode)

    /** The file of one being made, for what is still to be written into it. */
    override fun openFileDescriptor(uri: Uri, mode: String): ParcelFileDescriptor? =
        synchronized(new) { new[uri.toString()] }?.let { ParcelFileDescriptor.open(it.file, ParcelFileDescriptor.MODE_READ_WRITE) }
            ?: super.openFileDescriptor(uri, mode)

    override fun loadThumbnail(uri: Uri, side: Size, stop: CancellationSignal?): Bitmap =
        if (mine(uri)) PhotoShelf.small(asset(uri), side) ?: throw IOException("no picture")
        else super.loadThumbnail(uri, side, stop)

    override fun getType(uri: Uri): String? =
        if (!mine(uri)) super.getType(uri)
        else
            PhotoShelf.piece(asset(uri))?.uniformTypeIdentifier?.let {
                UTType.typeWithIdentifier(it)?.preferredMIMEType
            } ?: if (PhotoShelf.video(uri)) "video/*" else "image/*"

    override fun query(
        uri: Uri,
        columns: Array<String>?,
        where: String?,
        args: Array<String>?,
        order: String?,
    ): Cursor? =
        if (mine(uri)) PhotoShelf.list(PhotoShelf.video(uri), columns ?: arrayOf("_id", "_display_name"))
        else super.query(uri, columns, where, args, order)

    /** An iPhone shows what has been deleted only in its own Photos app. */
    override fun query(uri: Uri, columns: Array<String>?, args: Bundle?, stop: CancellationSignal?): Cursor? =
        if (mine(uri) && args?.containsKey(MediaStore.QUERY_ARG_MATCH_TRASHED) == true)
            MatrixCursor(columns ?: arrayOf("_id"))
        else super.query(uri, columns, args, stop)

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        if (!mine(uri)) return super.insert(uri, values)
        val name = values?.getAsString(MediaStore.MediaColumns.DISPLAY_NAME) ?: "photo.jpg"
        val folder = values?.getAsString(MediaStore.MediaColumns.RELATIVE_PATH).orEmpty().trimEnd('/')
        val made = Uri.parse(uri.toString() + "/new-" + nowMillis() + "-" + new.size)
        val file =
            File(Phone.app.cacheDir, "new").apply { mkdirs() }.let { File(it, made.lastPathSegment + "-" + name) }
        val album = if ('/' in folder) folder.substringAfterLast('/') else ""
        val taken = values?.getAsLong(MediaStore.MediaColumns.DATE_TAKEN) ?: 0L
        synchronized(new) { new[made.toString()] = New(file, name, PhotoShelf.video(uri), taken, album) }
        return made
    }

    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?): Int {
        val it = synchronized(new) { new[uri.toString()] } ?: return super.update(uri, values, where, args)
        if (it.id == 0L && values?.getAsInteger(MediaStore.MediaColumns.IS_PENDING) == 0) {
            try {
                it.id = PhotoShelf.add(it.file, it.name, it.video, it.taken, it.album)
            } finally {
                it.file.delete()
            }
        }
        return 1
    }

    override fun delete(uri: Uri, where: String?, args: Array<String>?): Int {
        val it = synchronized(new) { new.remove(uri.toString()) } ?: return super.delete(uri, where, args)
        it.file.delete()
        return 1
    }
}

fun photos() {
    ContentResolver.phone = PhotoResolver()
    Films.way = { uri, done ->
        val asset = if (uri.authority == "media") PhotoShelf.id(uri)?.let { PhotoShelf.asset(it) } else null
        if (asset != null) {
            val how = PHVideoRequestOptions().apply { networkAccessAllowed = true }
            PHImageManager.defaultManager().requestPlayerItemForVideo(asset, how) { item, _ -> done(item) }
        }
        asset != null
    }
    val whole =
        Permissions.Way({ PhotoShelf.all }, { PhotoShelf.refused }) { done -> PhotoShelf.ask { done(PhotoShelf.all) } }
    Permissions.ways["android.permission.READ_MEDIA_IMAGES"] = whole
    Permissions.ways["android.permission.READ_MEDIA_VIDEO"] = whole
    Permissions.ways["android.permission.READ_MEDIA_VISUAL_USER_SELECTED"] =
        Permissions.Way({ PhotoShelf.some }, { PhotoShelf.refused }) { done -> done(PhotoShelf.some) }
    // The iPhone's own markup page for a photo; what is changed there is kept as a new one.
    Doors.more += { i ->
        val at = i.data
        val mine = i.action == Intent.ACTION_EDIT && at?.authority == "media"
        if (mine) Markup.open(at!!)
        mine
    }
}
