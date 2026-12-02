package p0fixtures.bridge

// Outside every pre-approved bridge prefix, so tests exercise actual classloader resolution.
class DispatcherOne {
    companion object { init { System.setProperty("miquidass.p0.test.bridgeInitialized", "yes") } }
}
class DispatcherTwo
