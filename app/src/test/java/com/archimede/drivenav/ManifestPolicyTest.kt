package com.archimede.drivenav
import org.junit.Test
import org.junit.Assert.*
class ManifestPolicyTest{
 @Test fun paths(){assertTrue(ManifestPolicy.allowedPath("maps/italy.pmtiles"));assertFalse(ManifestPolicy.allowedPath("../x"));assertFalse(ManifestPolicy.allowedPath("maps/../x"));assertFalse(ManifestPolicy.allowedPath("maps/.."));assertFalse(ManifestPolicy.allowedPath("maps/a\\b"));assertFalse(ManifestPolicy.allowedPath("/maps/a"))}
}
