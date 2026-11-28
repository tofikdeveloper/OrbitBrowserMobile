// Orbit for Android, "keep playing in the background": pages keep believing
// they are visible, so music and videos don't stop when the screen turns off.
(() => {
  'use strict';
  try {
    Object.defineProperty(Document.prototype, 'hidden', { get() { return false; }, configurable: true });
    Object.defineProperty(Document.prototype, 'visibilityState', { get() { return 'visible'; }, configurable: true });
    Object.defineProperty(Document.prototype, 'webkitHidden', { get() { return false; }, configurable: true });
    const stop = e => e.stopImmediatePropagation();
    document.addEventListener('visibilitychange', stop, true);
    document.addEventListener('webkitvisibilitychange', stop, true);
  } catch (e) {}
})();
