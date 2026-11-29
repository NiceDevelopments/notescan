T.de = {
  name: "Deutsch", dir: "ltr",
  title: "Datenschutzerklärung",
  updated: "Stand: 19. November 2026",
  langLabel: "Sprache",
  footer: "NoteScan — Datenschutzerklärung",
  facts: [
    ["Fotos und Noten", "Bleiben auf dem Gerät"],
    ["Konto / Anmeldung", "Nicht erforderlich"],
    ["Werbung / Tracking", "Keines"],
    ["Internetzugriff", "Nur für Google-Play-Käufe und ML-Kit-Diagnose"]
  ],
  sections: [
    { h: "Kurz gesagt", p: [
      "NoteScan liest Klaviernoten aus Fotos und spielt sie ab. Erkennung, Notensatz und Wiedergabe laufen vollständig auf deinem Gerät, und die App <strong>sendet selbst keine Daten</strong>. Es gibt keinen Server des Anbieters, keine Nutzerkonten, keine Werbung und keine Analyse-Software. Der Anbieter erhebt keine personenbezogenen Daten."
    ]},
    { h: "Kamera, Fotos und Dateien", p: [
      "Zum Fotografieren von Noten fragt die App einmalig die Berechtigung <em>Kamera</em> ab. Die Kamera läuft nur, solange der Aufnahmebildschirm offen ist."
    ], ul: [
      "Fotos aus der Galerie wählst du mit der Android-Fotoauswahl. Die App erhält nur die Bilder, die du auswählst, und hat keinen Zugriff auf den Rest deiner Galerie.",
      "PDF- und MusicXML-Dateien öffnest du über den Android-Dateidialog. Die App erhält nur die gewählte Datei.",
      "Fotos, erkannte Noten, deine Korrekturen und Bleistiftnotizen liegen nur im App-eigenen Speicher auf deinem Gerät. Löschst du ein Stück, sind sie weg; deinstallierst du die App, wird alles entfernt.",
      "<strong>Es wird nichts hochgeladen.</strong> Fotos und Noten verlassen dein Gerät nie."
    ]},
    { h: "Texterkennung (Google ML Kit)", p: [
      "Um Titel, Tempoangaben und Fingersätze zu lesen, nutzt die App die Texterkennung von Google ML Kit. Das Erkennungsmodell ist in der App enthalten und läuft auf deinem Gerät; die Bilder werden nirgendwohin gesendet.",
      "Laut Google sendet ML Kit technische Nutzungs- und Leistungsdaten (Gerätetyp, App-Version, wie schnell die Erkennung lief und eine zufällige Kennung je Installation – nicht aber Bilder oder erkannten Text) verschlüsselt an Google, um den Dienst zu warten und zu verbessern. Der Anbieter dieser App erhält davon nichts. Einzelheiten: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Welche Daten auf dem Gerät liegen", p: [
      "Neben deinen Stücken speichert die App ein paar Einstellungen lokal: helle oder dunkle Darstellung, Takte je Zeile, ob Bleistiftnotizen und das aufgehellte Foto angezeigt werden, und ob NoteScan Pro gekauft wurde.",
      "Das sind keine personenbezogenen Daten, und sie verlassen dein Gerät nicht. Wenn du die Android-Datensicherung aktiviert hast, sichert Android App-Daten in dein Google-Konto; das ist eine Funktion des Betriebssystems, nicht der App."
    ]},
    { h: "Einmalkauf über Google Play", p: [
      "NoteScan ist kostenlos. Mehrere Seiten, PDF und die Übe-Werkzeuge lassen sich mit einem <strong>einmaligen In-App-Kauf</strong> („NoteScan Pro“) freischalten. Den Kauf wickelt Google Play ab: Die App fragt bei der Play-Store-App auf deinem Gerät nach, ob der Kauf vorliegt — einen eigenen Server hat sie nicht. Googles Kaufbibliothek (Google Play Billing Library) bringt die Android-Berechtigungen <em>Internet</em> und <em>Netzwerkstatus</em> mit; darüber kann Google technische Diagnosedaten zum Kaufvorgang an sich selbst übermitteln. Der Anbieter dieser App erhält davon nichts.",
      "Zahlungsdaten werden ausschließlich von Google verarbeitet; der Anbieter sieht weder Name noch Anschrift noch Zahlungsmittel. Dafür gilt Googles Datenschutzerklärung: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Berechtigungen im Überblick", ul: [
      "<strong>Kamera</strong> — nur zum Fotografieren von Noten, siehe oben.",
      "<strong>Google Play Billing</strong> — für den Einmalkauf über die Play-Store-App.",
      "<strong>Internet und Netzwerkstatus</strong> — bringen Googles Kauf- und ML-Kit-Bibliotheken mit, genutzt für die Kaufabwicklung und Googles Diagnosedaten; die App selbst sendet darüber keine Daten."
    ], p: [
      "Weitere Berechtigungen fordert die App nicht an. Es gibt keine Werbung, kein Tracking und keinen Server des Anbieters."
    ]},
    { h: "Kinder", p: [
      "Die App richtet sich an Musiker jeden Alters und erhebt von niemandem Daten — auch nicht von Kindern."
    ]},
    { h: "Offener Quellcode", p: [
      "NoteScan ist freie Software unter der AGPL-3.0. Der Quellcode ist öffentlich: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Änderungen dieser Erklärung", p: [
      "Sollte sich die Funktionsweise der App ändern, wird diese Seite entsprechend aktualisiert und das Datum oben angepasst."
    ]},
    { h: "Verantwortlich", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Deutschland"
    ]},
    { h: "Kontakt", p: [
      "Fragen zum Datenschutz beantworten wir gerne: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.en = {
  name: "English", dir: "ltr",
  title: "Privacy Policy",
  updated: "Last updated: 19 November 2026",
  langLabel: "Language",
  footer: "NoteScan — Privacy Policy",
  facts: [
    ["Photos and scores", "Stay on your device"],
    ["Account / sign-in", "Not required"],
    ["Ads / tracking", "None"],
    ["Internet access", "Only for Google Play purchases and ML Kit diagnostics"]
  ],
  sections: [
    { h: "In short", p: [
      "NoteScan reads piano sheet music from photos and plays it back. Recognition, engraving and playback run entirely on your device, and the app itself <strong>sends no data</strong>. There is no developer server, no user account, no advertising and no analytics software. The developer collects no personal data."
    ]},
    { h: "Camera, photos and files", p: [
      "To photograph sheet music, the app asks once for the <em>camera</em> permission. The camera only runs while the photo screen is open."
    ], ul: [
      "You choose photos from your gallery with the Android photo picker. The app only receives the pictures you select and has no access to the rest of your gallery.",
      "You open PDF and MusicXML files with the Android file dialog. The app only receives the file you choose.",
      "Photos, recognized notes, your corrections and pencil markings are stored only in the app’s own storage on your device. Deleting a piece removes them; uninstalling the app removes everything.",
      "<strong>Nothing is uploaded.</strong> Photos and sheet music never leave your device."
    ]},
    { h: "Text recognition (Google ML Kit)", p: [
      "To read titles, tempo markings and fingerings, the app uses Google ML Kit text recognition. The recognition model is built into the app and runs on your device; the images are not sent anywhere.",
      "According to Google, ML Kit sends technical usage and performance data (device type, app version, how fast recognition ran and a random per-installation identifier – but not images or recognized text), encrypted, to Google to maintain and improve the service. The developer of this app receives none of it. Details: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "What is stored on the device", p: [
      "Besides your pieces, the app stores a few settings locally: light or dark theme, bars per line, whether pencil markings and the brightened photo are shown, and whether NoteScan Pro has been purchased.",
      "None of this is personal data, and it does not leave your device. If you have Android backup enabled, Android saves app data to your Google account; that is a function of the operating system, not of this app."
    ]},
    { h: "One-time purchase on Google Play", p: [
      "NoteScan is free. Several pages, PDF and the practice tools can be unlocked with a <strong>one-time in-app purchase</strong> (“NoteScan Pro”). Google Play handles the purchase: the app asks the Play Store app on your device whether the purchase exists — it has no server of its own. Google’s billing library (Google Play Billing Library) brings the Android permissions <em>Internet</em> and <em>network state</em> with it; through them Google may transmit technical diagnostic data about the purchase to itself. The developer of this app receives none of it.",
      "Payment data is processed exclusively by Google; the developer never sees your name, address or payment method. Google’s privacy policy applies: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Permissions at a glance", ul: [
      "<strong>Camera</strong> — only to photograph sheet music, see above.",
      "<strong>Google Play Billing</strong> — for the one-time purchase through the Play Store app.",
      "<strong>Internet and network state</strong> — come with Google’s billing and ML Kit libraries and are used for purchases and Google’s diagnostic data; the app itself sends no data through them."
    ], p: [
      "The app requests no other permissions. There is no advertising, no tracking and no developer server."
    ]},
    { h: "Children", p: [
      "The app is aimed at musicians of any age and collects data from nobody — children included."
    ]},
    { h: "Open source", p: [
      "NoteScan is free software under the AGPL-3.0. The source code is public: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Changes to this policy", p: [
      "If the way the app works changes, this page will be updated accordingly and the date above adjusted."
    ]},
    { h: "Data controller", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Germany"
    ]},
    { h: "Contact", p: [
      "We are happy to answer privacy questions: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};
