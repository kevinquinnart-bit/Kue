package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Test

/** A person's photo address is built the way Wikimedia lays out its picture store. */
class PersonPhotoTest {
    @Test fun photoGoesStraightToThePictureStore() {
        // Wikimedia's own example: Example.jpg lives in a/a9.
        assertEquals(
            "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a9/Example.jpg/330px-Example.jpg",
            Credits.photoUrl("Example.jpg"),
        )
    }

    @Test fun spacesBecomeUnderscores() {
        val url = Credits.photoUrl("Tom Hanks TIFF 2019.jpg")
        assert(url.endsWith("/Tom_Hanks_TIFF_2019.jpg/330px-Tom_Hanks_TIFF_2019.jpg")) { url }
    }

    @Test fun otherKindsGoByCommons() {
        assertEquals(
            "https://commons.wikimedia.org/wiki/Special:FilePath/Sign.svg?width=330",
            Credits.photoUrl("Sign.svg"),
        )
    }
}
