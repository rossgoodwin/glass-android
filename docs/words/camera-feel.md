# Words: the camera sky and the feel

Strings in `app/src/main/res/values/strings_camera.xml`. Every row here differs from the words of Glass for iOS, or is
new, and is a draft for the author. Strings not listed are the iOS words unchanged (`camera_button`, `camera_on`,
`camera_off`, `camera_card_title`, `camera_card_more`, `camera_card_not`, `camera_card_ask`, `camera_refused`,
`camera_refused_open`, `camera_failed`).

The feel has no words.

| Key | iOS words | Android draft |
|---|---|---|
| `camera_card_line` | Camera shows what your back camera sees behind the glass, and the glass turns with wherever you point the phone. iOS will ask for the camera next. | Camera shows what your back camera sees behind the glass, and the glass turns with wherever you point the phone. Android will ask for the camera next. |
| `camera_card_account` | While Camera is on, Glass reads your back camera about 30 times a second and draws each picture behind the glass, darkened so the lines stay readable. Glass holds one picture at a time in memory, and the next replaces it. When the camera stops, the last picture fades from the screen over a few seconds and is gone. Glass never records a picture or writes one down, and sends nothing anywhere; it has no server to send it to. Nothing reaches your photos.<br><br>The camera stops when you turn Camera off, when the glass leaves the screen and when Glass goes to the background. While it runs, iOS shows its green camera dot. Camera doesn't come back on by itself the next time you open Glass.<br><br>The camera is on the declaration with everything else Glass reads. Glass keeps nothing from it, so there's nothing there to delete.<br><br>The sky on the glass doesn't line up with the picture point for point. Its directions come from the compass, not from what the camera sees. The faint ring on the glass marks the part of the sky the picture shows. | While Camera is on, Glass reads your back camera and draws its picture behind the glass up to 20 times a second, darkened so the lines stay readable. Glass holds only the latest picture in memory, and the next replaces it. When the camera stops, the last picture fades from the screen over a few seconds and is gone. Glass never records a picture or writes one down, and sends nothing anywhere; it has no server to send it to. Nothing reaches your photos.<br><br>The camera stops when you turn Camera off, when the glass leaves the screen and when Glass goes to the background. While it runs, Android shows its green camera dot (on Android 12 and later). Camera doesn't come back on by itself the next time you open Glass.<br><br>The camera is on the declaration with everything else Glass reads. Glass keeps nothing from it. It keeps one note, that Android has asked you for the camera, and you can delete that there.<br><br>The sky on the glass doesn't line up with the picture point for point. Its directions come from the compass, not from what the camera sees. |
| `declaration_cameraAsked` | (new: iOS keeps no record for the camera) | Camera, asked |
| `declaration_cameraAsked_drives` | (new) | That Android has asked you for the camera once. A press on Camera reads it to tell whether Android will ask again or you'd need Settings. Nothing the camera sees is kept. |
| `declaration_cameraAsked_after` | (new) | The Camera card comes back the next time you press Camera. |

What differs in fact, behind the words: up to 20 pictures a second where iOS says about 30; the green dot only from
Android 12; one record kept (that Android was asked) where iOS keeps none; no ring on the glass yet, so its sentence
is left out.

Two existing strings may want the author's eye once this is in, though this change leaves them alone:

- `declaration_camera_drives` (in `strings_declaration.xml`) reads "What your camera sees, drawn behind the glass
  while the camera is on." The iOS words are "What your back camera sees, drawn behind the glass while Camera is on."
- `declaration_apple_drives` reads "The first day you opened Glass, and the latest." With the knock, the apple's row
  also keeps how many bites the phone has knocked for (`apple.felt`). A draft: "The first day you opened Glass, the
  latest, and how many bites your phone has knocked for."
