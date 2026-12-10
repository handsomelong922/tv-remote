# ADB Unicode input: independent Android 9 proof

This is a lab fixture, not a user-facing feature or release. It avoids the
previous accessibility-tree editor and clipboard/keypress fallbacks. The lab
selects a small Android input method explicitly. It passes the committed UTF-8
string to the editor's InputConnection, using the same API as other IMEs.

The receiver is guarded at the Android component boundary by DUMP. A request
has no network listener, cannot install or switch the active input method, and
cannot read the field. An active eligible editor yields a one-use token; focus
changes invalidate all tokens. Password, private-editor and non-text fields
reject requests. No shell interpolation of arbitrary text, clipboard writes,
automatic submission or replay. The test uses synthetic data only.

Use a disposable API 28 emulator. The harness asserts exact text in the
application's field (not only whether commitText returned true), one-use
tokens, focus changes and password exclusion. The production app currently
does not call this helper. Do not enable or replace any input method on a real
TV without explicit user choice. Apps that implement their own on-screen search
without providing an Android InputConnection remain a separate case; on those
apps the interface must say it cannot send, not silently report success.

Integration gates: check ordinary-app rejection, and establish a stable
separate release identity and user-driven IME setup/rollback. Confirm manual
send on the user's original TV search first. Add live mode only after handling
same-editor ownership, replacement and deletion without sending to a newly
focused field. Never treat a transport acknowledgement as field verification.
