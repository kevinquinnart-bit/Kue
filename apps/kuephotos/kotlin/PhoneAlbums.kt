// v2026.12.25
package art.kquinn.kuephotos

import kue.parts.PhotoShelf
import platform.Photos.PHAsset
import platform.Photos.PHAssetCollection
import platform.Photos.PHAssetCollectionSubtypeAny
import platform.Photos.PHAssetCollectionTypeAlbum

/** The iPhone's own albums, each with everything in it: a photo can be in several. */
object PhoneAlbums {
    private var inside = emptyMap<String, Set<Long>>()

    /** Every album with something in it, those with the newest photos first. */
    fun all(shots: List<Shot>): List<Album> {
        val byId = shots.associateBy { it.id }
        val held = HashMap<String, Set<Long>>()
        val out = ArrayList<Album>()
        val found =
            PHAssetCollection.fetchAssetCollectionsWithType(
                PHAssetCollectionTypeAlbum,
                PHAssetCollectionSubtypeAny,
                null,
            )
        for (i in 0uL until found.count) {
            val album = found.objectAtIndex(i) as PHAssetCollection
            val list = PHAsset.fetchAssetsInAssetCollection(album, null)
            val mine =
                (0uL until list.count).mapNotNull { j ->
                    byId[PhotoShelf.number((list.objectAtIndex(j) as PHAsset).localIdentifier)]
                }
            val cover = mine.maxByOrNull { it.taken } ?: continue
            held[album.localIdentifier] = mine.map { it.id }.toSet()
            out += Album(album.localIdentifier, album.localizedTitle?.ifBlank { null } ?: "Album", cover, mine.size)
        }
        inside = held
        return out.sortedByDescending { it.cover.taken }
    }

    fun inside(id: String, all: List<Shot>): List<Shot> {
        val mine = inside[id] ?: return emptyList()
        return all.filter { it.id in mine }
    }
}
