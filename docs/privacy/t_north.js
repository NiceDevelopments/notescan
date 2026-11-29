T.sv = {
  name: "Svenska", dir: "ltr",
  title: "Integritetspolicy",
  updated: "Senast uppdaterad: 19 november 2026",
  langLabel: "Språk",
  footer: "NoteScan — Integritetspolicy",
  binding: "Den här översättningen tillhandahålls för att underlätta förståelsen. Endast den tyska versionen är bindande.",
  facts: [
    ["Foton och noter", "Stannar på enheten"],
    ["Konto / inloggning", "Behövs inte"],
    ["Reklam / spårning", "Ingen"],
    ["Internetåtkomst", "Endast för Google Play-köp och ML Kit-diagnostik"]
  ],
  sections: [
    { h: "Kort sagt", p: [
      "NoteScan läser pianonoter från foton och spelar upp dem. Igenkänning, notsättning och uppspelning sker helt på din enhet, och appen <strong>skickar inga data själv</strong>. Det finns ingen server hos utvecklaren, inga användarkonton, ingen reklam och ingen analysprogramvara. Utvecklaren samlar inte in några personuppgifter."
    ]},
    { h: "Kamera, foton och filer", p: [
      "För att fotografera noter ber appen en gång om behörigheten <em>Kamera</em>. Kameran körs bara medan fotoskärmen är öppen."
    ], ul: [
      "Foton från galleriet väljer du med Androids fotoväljare. Appen får bara de bilder du väljer och har ingen åtkomst till resten av galleriet.",
      "PDF- och MusicXML-filer öppnar du via Androids fildialog. Appen får bara den valda filen.",
      "Foton, igenkända noter, dina rättelser och blyertsanteckningar sparas bara i appens egen lagring på din enhet. Raderar du ett stycke försvinner de; avinstallerar du appen tas allt bort.",
      "<strong>Ingenting laddas upp.</strong> Foton och noter lämnar aldrig din enhet."
    ]},
    { h: "Textigenkänning (Google ML Kit)", p: [
      "För att läsa titlar, tempoangivelser och fingersättningar använder appen textigenkänningen i Google ML Kit. Modellen ingår i appen och körs på din enhet; bilderna skickas ingenstans.",
      "Enligt Google skickar ML Kit tekniska användnings- och prestandadata (till exempel enhetstyp och hur snabbt igenkänningen gick, men inte bilder eller igenkänd text) till Google för att underhålla och förbättra tjänsten. Utvecklaren av den här appen får inget av det. Mer information: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Vilka data som finns på enheten", p: [
      "Förutom dina stycken sparar appen några inställningar lokalt: ljust eller mörkt tema, takter per rad, om blyertsanteckningar och det ljusade fotot visas, och om NoteScan Pro har köpts.",
      "Det är inga personuppgifter och de lämnar inte din enhet. Om Android-säkerhetskopiering är på sparar Android appdata i ditt Google-konto; det är en funktion i operativsystemet, inte i appen."
    ]},
    { h: "Engångsköp via Google Play", p: [
      "NoteScan är gratis. Flera sidor, PDF och övningsverktygen låses upp med ett <strong>engångsköp i appen</strong> (”NoteScan Pro”). Google Play sköter köpet: appen frågar Play Butik-appen på din enhet om köpet finns — den har ingen egen server. Googles köpbibliotek (Google Play Billing Library) för med sig Android-behörigheterna <em>Internet</em> och <em>nätverksstatus</em>; via dem kan Google skicka tekniska diagnosdata om köpet till sig själv. Utvecklaren av den här appen får inget av det.",
      "Betalningsuppgifter behandlas uteslutande av Google; utvecklaren ser aldrig ditt namn, din adress eller ditt betalningssätt. Googles integritetspolicy gäller: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Behörigheter i korthet", ul: [
      "<strong>Kamera</strong> — bara för att fotografera noter, se ovan.",
      "<strong>Google Play Billing</strong> — för engångsköpet via Play Butik-appen.",
      "<strong>Internet och nätverksstatus</strong> — följer med Googles köp- och ML Kit-bibliotek och används för köp och Googles diagnosdata; appen själv skickar inga data den vägen."
    ], p: [
      "Appen begär inga andra behörigheter. Ingen reklam, ingen spårning, ingen server hos utvecklaren."
    ]},
    { h: "Barn", p: [
      "Appen riktar sig till musiker i alla åldrar och samlar inte in data från någon — inte heller från barn."
    ]},
    { h: "Öppen källkod", p: [
      "NoteScan är fri programvara under AGPL-3.0. Källkoden är offentlig: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Ändringar av denna policy", p: [
      "Om appens funktion ändras uppdateras den här sidan och datumet ovan justeras."
    ]},
    { h: "Personuppgiftsansvarig", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Tyskland"
    ]},
    { h: "Kontakt", p: [
      "Vi svarar gärna på frågor om integritet: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.da = {
  name: "Dansk", dir: "ltr",
  title: "Privatlivspolitik",
  updated: "Senest opdateret: 19. november 2026",
  langLabel: "Sprog",
  footer: "NoteScan — Privatlivspolitik",
  binding: "Denne oversættelse stilles til rådighed for at lette forståelsen. Kun den tyske version er bindende.",
  facts: [
    ["Fotos og noder", "Bliver på enheden"],
    ["Konto / login", "Ikke nødvendigt"],
    ["Reklamer / sporing", "Ingen"],
    ["Internetadgang", "Kun til Google Play-køb og ML Kit-diagnose"]
  ],
  sections: [
    { h: "Kort fortalt", p: [
      "NoteScan læser klavernoder fra fotos og afspiller dem. Genkendelse, nodesætning og afspilning sker helt på din enhed, og appen <strong>sender ikke selv nogen data</strong>. Der er ingen server hos udvikleren, ingen brugerkonti, ingen reklamer og ingen analysesoftware. Udvikleren indsamler ingen personoplysninger."
    ]},
    { h: "Kamera, fotos og filer", p: [
      "For at fotografere noder beder appen én gang om tilladelsen <em>Kamera</em>. Kameraet kører kun, mens fotoskærmen er åben."
    ], ul: [
      "Fotos fra galleriet vælger du med Androids fotovælger. Appen får kun de billeder, du vælger, og har ikke adgang til resten af dit galleri.",
      "PDF- og MusicXML-filer åbner du via Androids fildialog. Appen får kun den valgte fil.",
      "Fotos, genkendte noder, dine rettelser og blyantsnoter gemmes kun i appens eget lager på din enhed. Sletter du et stykke, forsvinder de; afinstallerer du appen, fjernes alt.",
      "<strong>Intet uploades.</strong> Fotos og noder forlader aldrig din enhed."
    ]},
    { h: "Tekstgenkendelse (Google ML Kit)", p: [
      "For at læse titler, tempoangivelser og fingersætninger bruger appen tekstgenkendelsen i Google ML Kit. Modellen er indbygget i appen og kører på din enhed; billederne sendes ingen steder hen.",
      "Ifølge Google sender ML Kit tekniske brugs- og ydelsesdata (fx enhedstype og hvor hurtigt genkendelsen kørte, men ikke billeder eller genkendt tekst) til Google for at vedligeholde og forbedre tjenesten. Udvikleren af denne app modtager intet af det. Detaljer: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Hvilke data der ligger på enheden", p: [
      "Ud over dine stykker gemmer appen nogle få indstillinger lokalt: lyst eller mørkt tema, takter pr. linje, om blyantsnoter og det lysnede foto vises, og om NoteScan Pro er købt.",
      "Det er ikke personoplysninger, og de forlader ikke din enhed. Hvis Android-backup er slået til, gemmer Android appdata på din Google-konto; det er en funktion i styresystemet, ikke i appen."
    ]},
    { h: "Engangskøb via Google Play", p: [
      "NoteScan er gratis. Flere sider, PDF og øveværktøjerne låses op med et <strong>engangskøb i appen</strong> (»NoteScan Pro«). Google Play håndterer købet: appen spørger Play Butik-appen på din enhed, om købet findes — den har ingen egen server. Googles købsbibliotek (Google Play Billing Library) medbringer Android-tilladelserne <em>Internet</em> og <em>netværksstatus</em>; via dem kan Google sende tekniske diagnosedata om købet til sig selv. Udvikleren af denne app modtager intet af det.",
      "Betalingsdata behandles udelukkende af Google; udvikleren ser aldrig dit navn, din adresse eller dit betalingsmiddel. Googles privatlivspolitik gælder: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Tilladelser i overblik", ul: [
      "<strong>Kamera</strong> — kun til at fotografere noder, se ovenfor.",
      "<strong>Google Play Billing</strong> — til engangskøbet via Play Butik-appen.",
      "<strong>Internet og netværksstatus</strong> — følger med Googles købs- og ML Kit-biblioteker og bruges til køb og Googles diagnosedata; appen selv sender ingen data den vej."
    ], p: [
      "Appen beder ikke om andre tilladelser. Ingen reklamer, ingen sporing, ingen server hos udvikleren."
    ]},
    { h: "Børn", p: [
      "Appen henvender sig til musikere i alle aldre og indsamler ikke data fra nogen — heller ikke fra børn."
    ]},
    { h: "Åben kildekode", p: [
      "NoteScan er fri software under AGPL-3.0. Kildekoden er offentlig: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Ændringer af denne politik", p: [
      "Hvis appens funktion ændres, opdateres denne side, og datoen ovenfor tilpasses."
    ]},
    { h: "Dataansvarlig", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Tyskland"
    ]},
    { h: "Kontakt", p: [
      "Vi besvarer gerne spørgsmål om privatliv: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.nb = {
  name: "Norsk bokmål", dir: "ltr",
  title: "Personvernerklæring",
  updated: "Sist oppdatert: 19. november 2026",
  langLabel: "Språk",
  footer: "NoteScan — Personvernerklæring",
  binding: "Denne oversettelsen er gitt for å gjøre forståelsen enklere. Bare den tyske versjonen er bindende.",
  facts: [
    ["Bilder og noter", "Blir på enheten"],
    ["Konto / pålogging", "Ikke nødvendig"],
    ["Reklame / sporing", "Ingen"],
    ["Internettilgang", "Bare for Google Play-kjøp og ML Kit-diagnostikk"]
  ],
  sections: [
    { h: "Kort fortalt", p: [
      "NoteScan leser pianonoter fra bilder og spiller dem av. Gjenkjenning, notesetting og avspilling skjer helt på enheten din, og appen <strong>sender ingen data selv</strong>. Det finnes ingen server hos utvikleren, ingen brukerkontoer, ingen reklame og ingen analyseprogramvare. Utvikleren samler ikke inn personopplysninger."
    ]},
    { h: "Kamera, bilder og filer", p: [
      "For å fotografere noter ber appen én gang om tillatelsen <em>Kamera</em>. Kameraet kjører bare mens fotoskjermen er åpen."
    ], ul: [
      "Bilder fra galleriet velger du med Androids bildevelger. Appen får bare bildene du velger, og har ikke tilgang til resten av galleriet.",
      "PDF- og MusicXML-filer åpner du via Androids fildialog. Appen får bare den valgte filen.",
      "Bilder, gjenkjente noter, rettelsene dine og blyantnotater lagres bare i appens egen lagring på enheten din. Sletter du et stykke, er de borte; avinstallerer du appen, fjernes alt.",
      "<strong>Ingenting lastes opp.</strong> Bilder og noter forlater aldri enheten din."
    ]},
    { h: "Tekstgjenkjenning (Google ML Kit)", p: [
      "For å lese titler, tempoangivelser og fingersetninger bruker appen tekstgjenkjenningen i Google ML Kit. Modellen er innebygd i appen og kjører på enheten din; bildene sendes ingen steder.",
      "Ifølge Google sender ML Kit tekniske bruks- og ytelsesdata (for eksempel enhetstype og hvor raskt gjenkjenningen gikk, men ikke bilder eller gjenkjent tekst) til Google for å vedlikeholde og forbedre tjenesten. Utvikleren av denne appen mottar ingenting av dette. Detaljer: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Hvilke data som ligger på enheten", p: [
      "I tillegg til stykkene dine lagrer appen noen få innstillinger lokalt: lyst eller mørkt tema, takter per linje, om blyantnotater og det lysnede bildet vises, og om NoteScan Pro er kjøpt.",
      "Dette er ikke personopplysninger, og de forlater ikke enheten din. Hvis Android-sikkerhetskopi er slått på, lagrer Android appdata i Google-kontoen din; det er en funksjon i operativsystemet, ikke i appen."
    ]},
    { h: "Engangskjøp via Google Play", p: [
      "NoteScan er gratis. Flere sider, PDF og øveverktøyene låses opp med et <strong>engangskjøp i appen</strong> («NoteScan Pro»). Google Play håndterer kjøpet: appen spør Play Butikk-appen på enheten din om kjøpet finnes — den har ingen egen server. Googles kjøpsbibliotek (Google Play Billing Library) har med seg Android-tillatelsene <em>Internett</em> og <em>nettverksstatus</em>; gjennom dem kan Google sende tekniske diagnosedata om kjøpet til seg selv. Utvikleren av denne appen mottar ingenting av dette.",
      "Betalingsdata behandles utelukkende av Google; utvikleren ser aldri navnet ditt, adressen din eller betalingsmåten. Googles personvernerklæring gjelder: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Tillatelser i korte trekk", ul: [
      "<strong>Kamera</strong> — bare for å fotografere noter, se over.",
      "<strong>Google Play Billing</strong> — for engangskjøpet via Play Butikk-appen.",
      "<strong>Internett og nettverksstatus</strong> — følger med Googles kjøps- og ML Kit-biblioteker og brukes til kjøp og Googles diagnosedata; appen selv sender ingen data den veien."
    ], p: [
      "Appen ber ikke om andre tillatelser. Ingen reklame, ingen sporing, ingen server hos utvikleren."
    ]},
    { h: "Barn", p: [
      "Appen er laget for musikere i alle aldre og samler ikke inn data fra noen — heller ikke fra barn."
    ]},
    { h: "Åpen kildekode", p: [
      "NoteScan er fri programvare under AGPL-3.0. Kildekoden er offentlig: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Endringer i denne erklæringen", p: [
      "Hvis appens virkemåte endres, oppdateres denne siden og datoen over justeres."
    ]},
    { h: "Behandlingsansvarlig", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Tyskland"
    ]},
    { h: "Kontakt", p: [
      "Vi svarer gjerne på spørsmål om personvern: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.fi = {
  name: "Suomi", dir: "ltr",
  title: "Tietosuojakäytäntö",
  updated: "Päivitetty viimeksi: 19.11.2026",
  langLabel: "Kieli",
  footer: "NoteScan — Tietosuojakäytäntö",
  binding: "Tämä käännös on tarkoitettu ymmärtämisen helpottamiseksi. Vain saksankielinen versio on sitova.",
  facts: [
    ["Kuvat ja nuotit", "Pysyvät laitteella"],
    ["Tili / kirjautuminen", "Ei tarvita"],
    ["Mainonta / seuranta", "Ei mitään"],
    ["Internet-yhteys", "Vain Google Play -ostoihin ja ML Kitin diagnostiikkaan"]
  ],
  sections: [
    { h: "Lyhyesti", p: [
      "NoteScan lukee pianonuotit valokuvista ja soittaa ne. Tunnistus, nuotinnus ja toisto tapahtuvat kokonaan laitteellasi, eikä sovellus <strong>itse lähetä mitään tietoja</strong>. Kehittäjällä ei ole palvelinta, käyttäjätilejä, mainontaa eikä analytiikkaohjelmistoa. Kehittäjä ei kerää henkilötietoja."
    ]},
    { h: "Kamera, kuvat ja tiedostot", p: [
      "Nuottien kuvaamista varten sovellus pyytää kerran <em>kameran</em> käyttöoikeutta. Kamera on käytössä vain, kun kuvausnäkymä on auki."
    ], ul: [
      "Valitset kuvat galleriasta Androidin kuvavalitsimella. Sovellus saa vain valitsemasi kuvat eikä pääse muuhun galleriaan.",
      "Avaat PDF- ja MusicXML-tiedostot Androidin tiedostoikkunalla. Sovellus saa vain valitun tiedoston.",
      "Kuvat, tunnistetut nuotit, korjauksesi ja lyijykynämerkinnät tallennetaan vain sovelluksen omaan tallennustilaan laitteellasi. Kappaleen poistaminen poistaa ne; sovelluksen poistaminen poistaa kaiken.",
      "<strong>Mitään ei ladata palvelimelle.</strong> Kuvat ja nuotit eivät koskaan poistu laitteeltasi."
    ]},
    { h: "Tekstintunnistus (Google ML Kit)", p: [
      "Otsikoiden, tempomerkintöjen ja sormitusten lukemiseen sovellus käyttää Google ML Kitin tekstintunnistusta. Malli on sovelluksen mukana ja toimii laitteellasi; kuvia ei lähetetä minnekään.",
      "Googlen mukaan ML Kit lähettää Googlelle teknisiä käyttö- ja suorituskykytietoja (esimerkiksi laitetyypin ja tunnistuksen nopeuden, mutta ei kuvia eikä tunnistettua tekstiä) palvelun ylläpitämiseksi ja parantamiseksi. Tämän sovelluksen kehittäjä ei saa niistä mitään. Lisätietoja: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Laitteelle tallennetut tiedot", p: [
      "Kappaleidesi lisäksi sovellus tallentaa paikallisesti muutaman asetuksen: vaalea tai tumma teema, tahteja riviä kohden, näytetäänkö merkinnät ja vaalennettu kuva sekä onko NoteScan Pro ostettu.",
      "Nämä eivät ole henkilötietoja, eivätkä ne poistu laitteeltasi. Jos Androidin varmuuskopiointi on päällä, Android tallentaa sovellustiedot Google-tilillesi; se on käyttöjärjestelmän toiminto, ei sovelluksen."
    ]},
    { h: "Kertaosto Google Playssa", p: [
      "NoteScan on maksuton. Useat sivut, PDF ja harjoitustyökalut avataan <strong>kertaluonteisella sovelluksen sisäisellä ostolla</strong> (”NoteScan Pro”). Google Play hoitaa oston: sovellus kysyy laitteesi Play Kauppa -sovellukselta, onko osto olemassa — sillä ei ole omaa palvelinta. Googlen ostokirjasto (Google Play Billing Library) tuo mukanaan Android-käyttöoikeudet <em>Internet</em> ja <em>verkon tila</em>; niiden kautta Google voi lähettää itselleen teknisiä diagnostiikkatietoja ostosta. Tämän sovelluksen kehittäjä ei saa niistä mitään.",
      "Maksutiedot käsittelee yksinomaan Google; kehittäjä ei koskaan näe nimeäsi, osoitettasi tai maksutapaasi. Googlen tietosuojakäytäntö on voimassa: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Käyttöoikeudet lyhyesti", ul: [
      "<strong>Kamera</strong> — vain nuottien kuvaamiseen, ks. yllä.",
      "<strong>Google Play Billing</strong> — kertaostoa varten Play Kauppa -sovelluksen kautta.",
      "<strong>Internet ja verkon tila</strong> — tulevat Googlen osto- ja ML Kit -kirjastojen mukana ja niitä käytetään ostoihin ja Googlen diagnostiikkatietoihin; sovellus itse ei lähetä niiden kautta tietoja."
    ], p: [
      "Sovellus ei pyydä muita käyttöoikeuksia. Ei mainontaa, ei seurantaa, ei kehittäjän palvelinta."
    ]},
    { h: "Lapset", p: [
      "Sovellus on tarkoitettu kaikenikäisille muusikoille eikä kerää tietoja keneltäkään — ei myöskään lapsilta."
    ]},
    { h: "Avoin lähdekoodi", p: [
      "NoteScan on vapaata ohjelmistoa AGPL-3.0-lisenssillä. Lähdekoodi on julkinen: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Muutokset tähän käytäntöön", p: [
      "Jos sovelluksen toiminta muuttuu, tämä sivu päivitetään ja yllä oleva päivämäärä muutetaan."
    ]},
    { h: "Rekisterinpitäjä", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Saksa"
    ]},
    { h: "Yhteystiedot", p: [
      "Vastaamme mielellämme tietosuojaa koskeviin kysymyksiin: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.pl = {
  name: "Polski", dir: "ltr",
  title: "Polityka prywatności",
  updated: "Ostatnia aktualizacja: 19 listopada 2026",
  langLabel: "Język",
  footer: "NoteScan — Polityka prywatności",
  binding: "To tłumaczenie ma ułatwić zrozumienie. Wiążąca jest wyłącznie wersja niemiecka.",
  facts: [
    ["Zdjęcia i nuty", "Zostają na urządzeniu"],
    ["Konto / logowanie", "Niepotrzebne"],
    ["Reklamy / śledzenie", "Brak"],
    ["Dostęp do internetu", "Tylko do zakupów w Google Play i diagnostyki ML Kit"]
  ],
  sections: [
    { h: "W skrócie", p: [
      "NoteScan odczytuje nuty fortepianowe ze zdjęć i je odtwarza. Rozpoznawanie, składanie nut i odtwarzanie odbywają się w całości na Twoim urządzeniu, a aplikacja <strong>sama nie wysyła żadnych danych</strong>. Nie ma serwera twórcy, kont użytkowników, reklam ani oprogramowania analitycznego. Twórca nie zbiera danych osobowych."
    ]},
    { h: "Aparat, zdjęcia i pliki", p: [
      "Aby fotografować nuty, aplikacja jednorazowo prosi o uprawnienie <em>Aparat</em>. Aparat działa tylko wtedy, gdy ekran robienia zdjęć jest otwarty."
    ], ul: [
      "Zdjęcia z galerii wybierasz za pomocą selektora zdjęć Androida. Aplikacja otrzymuje tylko wybrane obrazy i nie ma dostępu do reszty galerii.",
      "Pliki PDF i MusicXML otwierasz za pomocą okna plików Androida. Aplikacja otrzymuje tylko wybrany plik.",
      "Zdjęcia, rozpoznane nuty, Twoje poprawki i notatki ołówkiem są zapisywane wyłącznie w pamięci aplikacji na Twoim urządzeniu. Usunięcie utworu je kasuje; odinstalowanie aplikacji usuwa wszystko.",
      "<strong>Nic nie jest wysyłane.</strong> Zdjęcia i nuty nigdy nie opuszczają Twojego urządzenia."
    ]},
    { h: "Rozpoznawanie tekstu (Google ML Kit)", p: [
      "Do odczytywania tytułów, oznaczeń tempa i palcowania aplikacja używa rozpoznawania tekstu Google ML Kit. Model jest wbudowany w aplikację i działa na Twoim urządzeniu; obrazy nie są nigdzie wysyłane.",
      "Według Google ML Kit wysyła do Google techniczne dane o użyciu i wydajności (np. typ urządzenia i szybkość rozpoznawania, ale nie obrazy ani rozpoznany tekst) w celu utrzymania i ulepszania usługi. Twórca tej aplikacji niczego z tego nie otrzymuje. Szczegóły: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Jakie dane są na urządzeniu", p: [
      "Oprócz Twoich utworów aplikacja zapisuje lokalnie kilka ustawień: jasny lub ciemny motyw, takty w wierszu, czy pokazywać notatki i rozjaśnione zdjęcie oraz czy kupiono NoteScan Pro.",
      "Nie są to dane osobowe i nie opuszczają Twojego urządzenia. Jeśli kopia zapasowa Androida jest włączona, Android zapisuje dane aplikacji na Twoim koncie Google; to funkcja systemu, a nie aplikacji."
    ]},
    { h: "Jednorazowy zakup w Google Play", p: [
      "NoteScan jest bezpłatny. Kilka stron, PDF i narzędzia do ćwiczeń odblokowuje <strong>jednorazowy zakup w aplikacji</strong> („NoteScan Pro”). Zakup obsługuje Google Play: aplikacja pyta aplikację Sklep Play na Twoim urządzeniu, czy zakup istnieje — nie ma własnego serwera. Biblioteka zakupów Google (Google Play Billing Library) dodaje uprawnienia Androida <em>Internet</em> i <em>stan sieci</em>; za ich pomocą Google może przesyłać sobie techniczne dane diagnostyczne o zakupie. Twórca tej aplikacji niczego z tego nie otrzymuje.",
      "Dane płatnicze przetwarza wyłącznie Google; twórca nigdy nie widzi Twojego imienia, adresu ani metody płatności. Obowiązuje polityka prywatności Google: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Uprawnienia w skrócie", ul: [
      "<strong>Aparat</strong> — tylko do fotografowania nut, patrz wyżej.",
      "<strong>Google Play Billing</strong> — do jednorazowego zakupu przez aplikację Sklep Play.",
      "<strong>Internet i stan sieci</strong> — dodają je biblioteki zakupów i ML Kit od Google; służą do zakupów i danych diagnostycznych Google, a sama aplikacja nie wysyła nimi żadnych danych."
    ], p: [
      "Aplikacja nie prosi o inne uprawnienia. Brak reklam, śledzenia i serwera twórcy."
    ]},
    { h: "Dzieci", p: [
      "Aplikacja jest przeznaczona dla muzyków w każdym wieku i nie zbiera danych od nikogo — także od dzieci."
    ]},
    { h: "Otwarty kod źródłowy", p: [
      "NoteScan to wolne oprogramowanie na licencji AGPL-3.0. Kod źródłowy jest publiczny: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Zmiany tej polityki", p: [
      "Jeśli działanie aplikacji się zmieni, ta strona zostanie zaktualizowana, a data powyżej dostosowana."
    ]},
    { h: "Administrator danych", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Niemcy"
    ]},
    { h: "Kontakt", p: [
      "Chętnie odpowiemy na pytania dotyczące prywatności: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};

T.cs = {
  name: "Čeština", dir: "ltr",
  title: "Zásady ochrany osobních údajů",
  updated: "Naposledy aktualizováno: 19. listopadu 2026",
  langLabel: "Jazyk",
  footer: "NoteScan — Zásady ochrany osobních údajů",
  binding: "Tento překlad slouží ke snazšímu porozumění. Závazná je pouze německá verze.",
  facts: [
    ["Fotky a noty", "Zůstávají v zařízení"],
    ["Účet / přihlášení", "Není potřeba"],
    ["Reklama / sledování", "Žádné"],
    ["Přístup k internetu", "Jen pro nákupy v Google Play a diagnostiku ML Kit"]
  ],
  sections: [
    { h: "Ve zkratce", p: [
      "NoteScan čte klavírní noty z fotek a přehrává je. Rozpoznání, sazba not i přehrávání probíhají zcela ve tvém zařízení a aplikace <strong>sama neodesílá žádná data</strong>. Neexistuje server vývojáře, uživatelské účty, reklama ani analytický software. Vývojář neshromažďuje žádné osobní údaje."
    ]},
    { h: "Fotoaparát, fotky a soubory", p: [
      "K focení not si aplikace jednou vyžádá oprávnění <em>Fotoaparát</em>. Fotoaparát běží jen tehdy, když je otevřená obrazovka focení."
    ], ul: [
      "Fotky z galerie vybíráš pomocí výběru fotek v Androidu. Aplikace dostane jen vybrané obrázky a nemá přístup ke zbytku galerie.",
      "Soubory PDF a MusicXML otevíráš přes dialog souborů v Androidu. Aplikace dostane jen vybraný soubor.",
      "Fotky, rozpoznané noty, tvé opravy a poznámky tužkou se ukládají jen do vlastního úložiště aplikace ve tvém zařízení. Smazáním skladby zmizí; odinstalováním aplikace se odstraní vše.",
      "<strong>Nic se nenahrává.</strong> Fotky a noty nikdy neopustí tvé zařízení."
    ]},
    { h: "Rozpoznávání textu (Google ML Kit)", p: [
      "Ke čtení názvů, temp a prstokladů používá aplikace rozpoznávání textu Google ML Kit. Model je součástí aplikace a běží ve tvém zařízení; obrázky se nikam neodesílají.",
      "Podle Googlu ML Kit odesílá Googlu technické údaje o používání a výkonu (např. typ zařízení a rychlost rozpoznání, ne však obrázky ani rozpoznaný text) za účelem údržby a zlepšování služby. Vývojář této aplikace z toho nedostává nic. Podrobnosti: <a href=\"https://developers.google.com/ml-kit/android-data-disclosure\">developers.google.com/ml-kit/android-data-disclosure</a>."
    ]},
    { h: "Jaká data jsou v zařízení", p: [
      "Kromě tvých skladeb ukládá aplikace místně několik nastavení: světlý nebo tmavý motiv, počet taktů na řádek, zda se zobrazují poznámky a zesvětlená fotka a zda byl zakoupen NoteScan Pro.",
      "Nejde o osobní údaje a neopouštějí tvé zařízení. Pokud máš zapnuté zálohování Androidu, Android ukládá data aplikací do tvého účtu Google; je to funkce systému, ne aplikace."
    ]},
    { h: "Jednorázový nákup přes Google Play", p: [
      "NoteScan je zdarma. Více stránek, PDF a nástroje pro cvičení se odemykají <strong>jednorázovým nákupem v aplikaci</strong> („NoteScan Pro“). Nákup vyřizuje Google Play: aplikace se zeptá aplikace Obchod Play ve tvém zařízení, zda nákup existuje — vlastní server nemá. Knihovna nákupů Googlu (Google Play Billing Library) přináší oprávnění Androidu <em>Internet</em> a <em>stav sítě</em>; jejich prostřednictvím může Google sám sobě posílat technická diagnostická data o nákupu. Vývojář této aplikace z toho nedostává nic.",
      "Platební údaje zpracovává výhradně Google; vývojář nikdy neuvidí tvé jméno, adresu ani platební metodu. Platí zásady ochrany soukromí Googlu: <a href=\"https://policies.google.com/privacy\">policies.google.com/privacy</a>."
    ]},
    { h: "Oprávnění v přehledu", ul: [
      "<strong>Fotoaparát</strong> — jen k focení not, viz výše.",
      "<strong>Google Play Billing</strong> — pro jednorázový nákup přes aplikaci Obchod Play.",
      "<strong>Internet a stav sítě</strong> — přinášejí je knihovny nákupů a ML Kit od Googlu a slouží k nákupům a diagnostickým datům Googlu; aplikace sama jimi žádná data neodesílá."
    ], p: [
      "Aplikace nežádá žádná další oprávnění. Žádná reklama, žádné sledování, žádný server vývojáře."
    ]},
    { h: "Děti", p: [
      "Aplikace je určena hudebníkům každého věku a neshromažďuje data od nikoho — ani od dětí."
    ]},
    { h: "Otevřený zdrojový kód", p: [
      "NoteScan je svobodný software pod licencí AGPL-3.0. Zdrojový kód je veřejný: <a href=\"https://github.com/NiceDevelopments/notescan\">github.com/NiceDevelopments/notescan</a>."
    ]},
    { h: "Změny těchto zásad", p: [
      "Pokud se fungování aplikace změní, tato stránka se aktualizuje a datum výše se upraví."
    ]},
    { h: "Správce údajů", p: [
      "Gideon Hoja<br>Maschstraße 36<br>38114 Braunschweig<br>Německo"
    ]},
    { h: "Kontakt", p: [
      "Na dotazy k ochraně soukromí rádi odpovíme: <a href=\"mailto:verynicedevelopments@gmail.com\">verynicedevelopments@gmail.com</a>"
    ]}
  ]
};
