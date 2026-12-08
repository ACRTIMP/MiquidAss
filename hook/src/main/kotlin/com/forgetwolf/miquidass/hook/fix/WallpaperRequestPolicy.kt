package com.forgetwolf.miquidass.hook.fix

/** Source completion may precede dozing; later showing callbacks retain the alpha14 gate. */
internal object WallpaperRequestPolicy {
    fun permits(showing: Boolean?, occluded: Boolean?, injectorShowing: Boolean?,
                hiding: Boolean?, wakeAndUnlocking: Boolean?, goingAway: Boolean?,
                sourceEvent: Boolean, dozing: Boolean?, handleShow: Boolean): Boolean =
        showing == true && occluded == false && injectorShowing == true &&
            hiding == false && wakeAndUnlocking == false && goingAway == false &&
            (sourceEvent || dozing == true || handleShow)
}
