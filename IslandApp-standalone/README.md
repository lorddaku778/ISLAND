# Island
Dynamic Island pill for the Ola S1 screen (top centre). Clock and battery in the pill; tap to open a music card.
It is an accessibility service, so it shows above the S1 HMI screen too.
Setup (once, wireless ADB):
  pm grant com.asjohn720.island android.permission.WRITE_SECURE_SETTINGS
  cmd notification allow_listener com.asjohn720.island/com.asjohn720.island.NotifListener
Then tap the Island app: it switches itself on. Tap again to hide / show.
