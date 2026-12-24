// v2026.12.24
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** A person's photo address is built the way Wikimedia lays out its picture store. */
class PersonPhotoTest {
    @Test
    fun photoGoesStraightToThePictureStore() {
        // Wikimedia's own example: Example.jpg lives in a/a9.
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a9/Example.jpg/330px-Example.jpg",
            Credits.photoUrl("Example.jpg"),
        )
    }

    @Test
    fun spacesBecomeUnderscores() {
        val url = Credits.photoUrl("Tom Hanks TIFF 2019.jpg")
        assert(url.endsWith("/Tom_Hanks_TIFF_2019.jpg/330px-Tom_Hanks_TIFF_2019.jpg")) { url }
    }

    @Test
    fun otherKindsGoByCommons() {
        assertEquals(
            "https://commons.wikimedia.org/wiki/Special:FilePath/Sign.svg?width=330",
            Credits.photoUrl("Sign.svg"),
        )
    }
}

/** A person's films from Wikidata's one answer, and favourite people kept and read back. */
class PersonFilmsTest {
    @Test
    fun actedAndDirectedComeApart() {
        val answer =
            """{"results":{"bindings":[
          {"role":{"value":"acted"},"imdb":{"value":"tt0109830"},"title":{"value":"Forrest Gump"},"first":{"value":"1994-07-06T00:00:00Z"}},
          {"role":{"value":"directed"},"imdb":{"value":"tt0117887"},"title":{"value":"That Thing You Do!"},"first":{"value":"1996-10-04T00:00:00Z"}},
          {"role":{"value":"acted"},"imdb":{"value":"tt0109830"},"title":{"value":"Forrest Gump"}},
          {"role":{"value":"acted"},"imdb":{"value":"Q123"},"title":{"value":"No number"}}
        ]}}"""
        val (acted, directed) = Credits.parseFilms(answer)
        assertEquals(listOf("Forrest Gump"), acted.map { it.title })
        assertEquals(1994, acted[0].year)
        assertEquals(listOf("tt0117887"), directed.map { it.imdb })
    }

    @Test
    fun favouritePeopleReadBackAsWritten() {
        val list = listOf(Credits.Person("Q2263", "Tom Hanks", "American actor", "https://x/y.jpg"))
        val back = FavouritePeople.read(FavouritePeople.write(list))
        assertEquals("Q2263", back[0].id)
        assertEquals("Tom Hanks", back[0].name)
        assertEquals("https://x/y.jpg", back[0].photo)
        assertEquals(emptyList<Credits.Person>(), FavouritePeople.read("not json"))
    }
}
