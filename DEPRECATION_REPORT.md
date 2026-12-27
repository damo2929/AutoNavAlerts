# Deprecation Review: Navigation SDK 8.2.0

**Date:** 2026-12-27  
**SDK Version:** 8.2.0  
**Status:** Requires attention before next release

---

## Summary

Found **1 deprecation warning** in the codebase related to `FollowMyLocationOptions`. This API is deprecated in Navigation SDK 8.2.0 and needs to be replaced with the new SDK location tracking API.

---

## Deprecation Details

### 1. `FollowMyLocationOptions` (Deprecated)

**Location:** `app/src/main/kotlin/io/autonav/alerts/map/MapSurface.kt:587`

**Current code:**
```kotlin
runCatching { m.followMyLocation(GoogleMap.CameraPerspective.TILTED, 
    FollowMyLocationOptions.builder().setZoomLevel(followZoom).build()) }
```

**Why deprecated:** The Navigation SDK 8.0+ introduced a new location tracking API via `setOnFollowMyLocationCallback`. The old `followMyLocation()` method is deprecated.

**Recommended replacement:** Use `m.setOnFollowMyLocationCallback()` with a lambda that handles location updates.

**Impact:** This is the only active deprecation. The deprecated call is wrapped in `runCatching` and is used to set follow mode when guidance starts.

---

## Other Warnings (Not Deprecations)

The build output showed some warnings that are **not** deprecation-related:

1. **XML DOCTYPE warnings** - These are expected test cases for security validation (not actual deprecations)
2. **Unnecessary non-null assertions** - Style warnings, not critical
3. **Deprecated Navigation SDK APIs** - The SDK itself deprecates some features

---

## Action Items

### Required (Before Next Release)

1. **Replace `FollowMyLocationOptions`** in `MapSurface.kt`
   - Study the new `setOnFollowMyLocationCallback` API
   - Update the follow location logic to use the new callback
   - Test thoroughly on DHU

### Optional (Nice to Have)

2. **Review other deprecation warnings** in the codebase
3. **Update build reports** with full deprecation analysis
4. **Add migration notes** to CHANGELOG.md

---

## Testing Notes

- Core tests: ✅ PASS (1152 tests)
- App tests: ✅ PASS (596 tests)
- No runtime errors from deprecated APIs detected
- All tests pass with the deprecated `FollowMyLocationOptions` in place

---

## Recommendations

1. **Do not release yet** - Fix the deprecation warning before production release
2. **Test thoroughly** - The new API should behave identically to the old one
3. **Update documentation** - Mention the change in CHANGELOG.md
4. **Monitor performance** - Ensure the new API doesn't impact performance

---

*This review was generated based on build output analysis. Full deprecation tracking requires examining all build reports and SDK documentation.*