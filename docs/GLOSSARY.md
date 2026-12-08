# Product glossary

Shared product and security terminology for every whsp client. `en-GB` is the source of truth: [the web messages](../web/messages/en-GB.json), [the Android and iOS strings](../mobile/shared/src/commonMain/composeResources/values/strings.xml) and the iOS notification `.lproj` files must use the exact same words for each term in every locale.

## Voice and address

Every locale keeps the voice in [design/LANGUAGE.md](../design/LANGUAGE.md) (§Voice): plain, direct sentences, no marketing, no exclamation marks, sentence case everywhere, curly quotes and apostrophes, and real ellipses (`…`).

Choose formal or informal second-person address **once per locale**, document it here before translating, and use it across the site, web app, mobile apps and notifications:

| Locale | Address | Notes |
| --- | --- | --- |
| `en-GB` | `you` / `your` | Source of truth. |
| `de` | `du` / `dein` | Informal second person, lowercase in running text (direct plain voice for developers and self-hosters; imperatives without `!`). |
| `fr` | `vous` / `votre` (`vos`) | Polite plural/formal standard for French security and developer UIs; infinitives in standalone button labels, `vous` imperatives without `!` in prose. |
| `es` | `tú` / `tu` (`tus`) | Plain informal second person, lowercase in running text; infinitives or informal `tú` imperatives without `!` in buttons and actions. |
| `pt-BR` | `você` / `seu` (`sua`, `seus`, `suas`) | Brazilian Portuguese plain second person; infinitives in buttons, `você` verb forms in prose without `!`. |
| `it` | `tu` / `tuo` (`tua`, `tuoi`, `tue`) | Plain informal second person, lowercase in running text; 2nd-person `tu` imperatives or infinitives without `!` in buttons. |
| `nl` | `je` / `jij` / `jouw` | Plain informal second person, lowercase (`je` / `jouw` default, `jij` only for contrast); infinitives or plain imperatives without `!`. |
| `pl` | `ty` / `twój` (`twoja`, `twoje`) | Plain informal second person, lowercase in running text (never capitalised); infinitives or concise 2nd-person imperatives without `!` in buttons. |
| `tr` | `sen` / `senin` | Plain informal second person; concise imperatives or verbal nouns in buttons without `!`. |
| `ru` | `вы` / `ваш` (`ваша`, `ваше`, `ваши`) | Lowercase polite/neutral `вы` in running text (standard in Russian software and security apps; never capitalised mid-sentence); infinitives in buttons, polite imperatives without `!` in prose. |
| `uk` | `ви` / `ваш` (`ваша`, `ваше`, `ваші`) | Lowercase polite/neutral `ви` in running text (standard in Ukrainian software and security apps; never capitalised mid-sentence); infinitives in buttons, polite imperatives without `!` in prose. |
| `ja` | `です・ます` | Polite, clear technical Japanese in sentences; plain verb/noun forms in buttons and labels; avoid `あなた` unless disambiguation is needed; no `！`. |
| `ko` | `해요체` | Polite, clear modern Korean app UI (`-어요`/`-아요`/`-세요`) in sentences; concise noun/action labels in buttons; avoid `당신`; no `!`. |
| `zh-Hans` | `你` / `你的` | Plain second person; concise verb-object phrases in buttons; no `！`. |

## Terminology

The terminology tables are split across language groups for readability (`de` is locked from Phase 2/3; `fr`–`nl`, `pl`–`uk`, and `ja`–`zh-Hans` cover Phases 4 and 5). All three tables share the exact same `en-GB` term rows.

### Base, German and Western European (`en-GB`, `de`, `fr`, `es`, `pt-BR`, `it`, `nl`)

| `en-GB` | Meaning | `de` | `fr` | `es` | `pt-BR` | `it` | `nl` |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `whsp` | Product and brand name (always lowercase) | `whsp` | `whsp` | `whsp` | `whsp` | `whsp` | `whsp` |
| `account` | User account holding an email, auth keys and encrypted vault | `Konto` (pl. `Konten`) | `compte` (m.) | `cuenta` (f.) | `conta` (f.) | `account` (m.) | `account` (pl. `accounts`) |
| `sign in` | Authenticate to an account with email and password | `anmelden` / `Anmelden` | `se connecter` / `Se connecter` | `iniciar sesión` / `Iniciar sesión` | `entrar` / `Entrar` | `accedere` / `Accedi` | `inloggen` / `Inloggen` |
| `sign up` / `create an account` | Register a new account | `registrieren` / `Konto erstellen` | `s’inscrire` / `Créer un compte` | `registrarse` / `Crear una cuenta` | `cadastrar-se` / `Criar uma conta` | `registrarsi` / `Crea un account` | `registreren` / `Account aanmaken` |
| `unlock` | Re-derive keys on a signed-in device whose vault is locked | `entsperren` / `Entsperren` | `déverrouiller` / `Déverrouiller` | `desbloquear` / `Desbloquear` | `desbloquear` / `Desbloquear` | `sbloccare` / `Sblocca` | `ontgrendelen` / `Ontgrendelen` |
| `lock` | Clear decrypted keys from memory while keeping the session | `sperren` / `Sperren` | `verrouiller` / `Verrouiller` | `bloquear` / `Bloquear` | `bloquear` / `Bloquear` | `bloccare` / `Blocca` | `vergrendelen` / `Vergrendelen` |
| `sign out` | End the active session on this device | `abmelden` / `Abmelden` | `se déconnecter` / `Se déconnecter` | `cerrar sesión` / `Cerrar sesión` | `sair` / `Sair` | `uscire` / `Esci` | `uitloggen` / `Uitloggen` |
| `recover account` | Regain access and set a new password using the recovery key | `Konto wiederherstellen` | `Récupérer votre compte` | `Recuperar tu cuenta` | `Recuperar sua conta` | `Recupera il tuo account` | `Account herstellen` |
| `delete account` | Permanently erase the account, vault, messages and sessions | `Konto löschen` | `Supprimer le compte` | `Eliminar cuenta` | `Excluir conta` | `Elimina account` | `Account verwijderen` |
| `password` | Secret string entered to authenticate and unlock the vault | `Passwort` (pl. `Passwörter`) | `mot de passe` (m.) | `contraseña` (f.) | `senha` (f.) | `password` (f.) | `wachtwoord` (pl. `wachtwoorden`) |
| `passphrase` | Multi-word password made of unrelated words | `Passphrase` | `phrase secrète` | `frase de contraseña` | `frase secreta` | `passphrase` | `wachtwoordzin` |
| `recovery key` | One-time `whsp_rec_…` key shown at sign-up to reset a forgotten password | `Wiederherstellungsschlüssel` | `clé de récupération` | `clave de recuperación` | `chave de recuperação` | `chiave di recupero` | `herstelsleutel` |
| `vault` | Client-encrypted store containing the account’s topics and their keys | `Tresor` | `coffre` (m.) | `bóveda` (f.) | `cofre` (m.) | `cassaforte` (f.) | `kluis` |
| `topic` / `topics` | Named notification channel belonging to an account | `Topic` (n., pl. `Topics`) | `sujet` (m., pl. `sujets`) | `tema` (m., pl. `temas`) | `tópico` (m., pl. `tópicos`) | `topic` (m., invar.) | `topic` (pl. `topics`) |
| `topic ID` | Server-visible identifier derived from a topic’s public key | `Topic-ID` | `ID du sujet` | `ID del tema` | `ID do tópico` | `ID del topic` | `topic-ID` |
| `mute` / `muted` | Stop a topic's notifications on every device and leave it out of All (the inbox's and `whsp sub` with no topic) without deleting it; its messages show when it's picked | `stummschalten` / `stummgeschaltet` | `mettre en sourdine` / `en sourdine` | `silenciar` / `silenciado` | `silenciar` / `silenciado` | `silenziare` / `silenziato` | `dempen` / `gedempt` |
| `unmute` | Bring a muted topic's notifications back, and its messages into All again | `Stummschaltung aufheben` | `retirer de la sourdine` | `quitar silencio` | `reativar` | `riattivare` | `dempen opheffen` |
| `message` | Decrypted notification payload (title, body, tags, action links) | `Nachricht` (pl. `Nachrichten`) | `message` (m., pl. `messages`) | `mensaje` (m., pl. `mensajes`) | `mensagem` (f., pl. `mensagens`) | `messaggio` (m., pl. `messaggi`) | `bericht` (pl. `berichten`) |
| `inbox` | View showing decrypted messages: from every unmuted topic under All, or from the one topic picked, muted or not | `Posteingang` | `Boîte de réception` | `Bandeja de entrada` | `Caixa de entrada` | `Posta in arrivo` | `Postvak IN` |
| `send` | Encrypt and submit a message to a topic | `senden` / `Senden` | `envoyer` / `Envoyer` | `enviar` / `Enviar` | `enviar` / `Enviar` | `inviare` / `Invia` | `verzenden` / `Verzenden` |
| `seal` / `sealed` | Encrypt with a topic's public key; on a sealed topic, done locally so the relay never sees plaintext (`Vault sealed`) | `versiegeln` / `versiegelt` | `sceller` / `scellé` | `sellar` / `sellado` | `selar` / `selado` | `sigillare` / `sigillato` | `verzegelen` / `verzegeld` |
| `sealed topic` | A topic whose senders seal each message before it leaves, end to end; the default way a topic receives messages, fixed when it's made | `versiegeltes Topic` (label `Versiegelt`) | `sujet scellé` (label `Scellé`) | `tema sellado` (label `Sellado`) | `tópico selado` (label `Selado`) | `topic sigillato` (label `Sigillato`) | `verzegeld topic` (label `Verzegeld`) |
| `webhook` / `webhook topic` | A topic anything can post to at a private URL; the server seals each message as it arrives and stores only that. `Webhook URL` is that address | `Webhook` (m.), `Webhook-Topic`, `Webhook-URL` | `webhook` (m.), `sujet webhook`, `URL du webhook` | `webhook` (m.), `tema webhook`, `URL del webhook` | `webhook` (m.), `tópico webhook`, `URL do webhook` | `webhook` (m.), `topic webhook`, `URL del webhook` | `webhook`, `webhook-topic`, `webhook-URL` |
| `ciphertext` | Encrypted payload carried by the relay | `Geheimtext` | `texte chiffré` | `texto cifrado` | `texto cifrado` | `testo cifrato` | `cijfertekst` |
| `plaintext` | Unencrypted message text before sealing or after opening | `Klartext` | `texte en clair` | `texto plano` | `texto simples` | `testo in chiaro` | `platte tekst` |
| `envelope` | Sealed binary/base64url message package sent to the relay | `Umschlag` | `enveloppe` (f.) | `sobre` (m.) | `envelope` (m.) | `busta` (f.) | `envelop` |
| `publish key` | Write-only `whsp_pub_…` key that sends to one topic and cannot read | `Sendeschlüssel` | `clé de publication` | `clave de publicación` | `chave de publicação` | `chiave di pubblicazione` | `publicatiesleutel` |
| `secret key` | Read/decrypt `whsp_sec_…` key for a single topic | `Geheimschlüssel` | `clé secrète` | `clave secreta` | `chave secreta` | `chiave segreta` | `geheime sleutel` |
| `session` | Authenticated device grant (`whsp_tok_…`) on the server | `Sitzung` (pl. `Sitzungen`) | `session` (f., pl. `sessions`) | `sesión` (f., pl. `sesiones`) | `sessão` (f., pl. `sessões`) | `sessione` (f., pl. `sessioni`) | `sessie` (pl. `sessies`) |
| `device` | A browser, phone or CLI terminal signed in to an account | `Gerät` (pl. `Geräte`) | `appareil` (m., pl. `appareils`) | `dispositivo` (m., pl. `dispositivos`) | `dispositivo` (m., pl. `dispositivos`) | `dispositivo` (m., pl. `dispositivi`) | `apparaat` (pl. `apparaten`) |
| `pair` | Link a CLI terminal to an account via browser approval | `koppeln` | `associer` | `vincular` | `vincular` | `associare` | `koppelen` |
| `CLI sign-in` | Terminal authentication approved in a signed-in browser | `CLI-Anmeldung` | `connexion CLI` | `inicio de sesión en CLI` | `acesso via CLI` | `accesso CLI` | `CLI-aanmelding` |
| `approve sign-in` | Confirm a pending CLI pairing request | `Anmeldung bestätigen` | `Approuver la connexion` | `Aprobar inicio de sesión` | `Aprovar acesso` | `Approva accesso` | `Aanmelding goedkeuren` |
| `approval code` (`short code`) | Short verification code shown on both terminal and browser during pairing | `Bestätigungscode` (`Code`) | `code d’approbation` (`code`) | `código de aprobación` (`código`) | `código de aprovação` (`código`) | `codice di approvazione` (`codice`) | `goedkeuringscode` (`code`) |
| `priority` | Message urgency level from 1 to 5 | `Priorität` | `priorité` | `prioridad` | `prioridade` | `priorità` | `prioriteit` |
| `min` / `low` / `default` / `high` / `max` | The five priority levels (`Min priority` … `Max priority` in channels) | `minimal` / `niedrig` / `normal` / `hoch` / `maximal` (`Minimale Priorität` … `Maximale Priorität`) | `minimale` / `basse` / `normale` / `haute` / `maximale` (`Priorité minimale` … `Priorité maximale`) | `mínima` / `baja` / `normal` / `alta` / `máxima` (`Prioridad mínima` … `Prioridad máxima`) | `mínima` / `baixa` / `padrão` / `alta` / `máxima` (`Prioridade mínima` … `Prioridade máxima`) | `minima` / `bassa` / `normale` / `alta` / `massima` (`Priorità minima` … `Priorità massima`) | `minimaal` / `laag` / `normaal` / `hoog` / `maximaal` (`Minimale prioriteit` … `Maximale prioriteit`) |
| `lifetime` | How long the relay keeps a message (`Keep for`, `kept …`) | `Aufbewahrungsdauer` (`Aufbewahren für`, `gespeichert für …`) | `durée de conservation` (`Conserver pendant`, `conservé …`) | `duración` (`Conservar durante`, `conservado …`) | `tempo de retenção` (`Manter por`, `mantido …`) | `durata di conservazione` (`Conserva per`, `conservato …`) | `bewaartijd` (`Bewaren voor`, `bewaard …`) |
| `expires` / `expired` | When a message or pairing code stops being valid | `läuft ab` / `abgelaufen` | `expire` / `expiré` | `caduca` / `caducado` | `expira` / `expirado` | `scade` / `scaduto` | `verloopt` / `verlopen` |
| `relay` | Server component that stores and forwards only ciphertext | `Relay` (n.) | `relais` (m.) | `relé` (m.) | `relay` (m.) | `relay` (m.) | `relay` |
| `server` | Hosted (`whsp.dev`) or self-hosted backend instance | `Server` (m.) | `serveur` (m.) | `servidor` (m.) | `servidor` (m.) | `server` (m.) | `server` |
| `self-host` / `self-hosting` | Run your own `whsp-server` instance | `selbst hosten` / `Self-Hosting` | `auto-héberger` / `auto-hébergement` | `autoalojar` / `autoalojamiento` | `auto-hospedar` / `auto-hospedagem` | `ospitare in proprio` / `self-hosting` | `zelf hosten` / `self-hosting` |
| `human check` | Anti-bot verification step during sign-up (Turnstile) | `Sicherheitsprüfung` | `vérification humaine` | `verificación humana` | `verificação humana` | `verifica umana` | `menselijke controle` |
| `notification` | System or browser alert shown when a message arrives | `Benachrichtigung` (pl. `Benachrichtigungen`) | `notification` (f., pl. `notifications`) | `notificación` (f., pl. `notificaciones`) | `notificação` (f., pl. `notificações`) | `notifica` (f., pl. `notifiche`) | `melding` (pl. `meldingen`) |
| `push wake-up` | Data-only push signal that wakes the mobile app to fetch messages | `Push-Wecksignal` (`aufwecken` as verb) | `signal de réveil push` (`réveiller`) | `señal de activación push` (`activar`) | `sinal de ativação push` (`ativar`) | `segnale di risveglio push` (`risvegliare`) | `push-weksignaal` (`wakker maken`) |
| `theme` (`System`, `Light`, `Dark`) | Colour scheme setting | `Design` (`System`, `Hell`, `Dunkel`) | `Thème` (`Système`, `Clair`, `Sombre`) | `Aspecto` (`Sistema`, `Claro`, `Oscuro`) | `Tema` (`Sistema`, `Claro`, `Escuro`) | `Tema` (`Sistema`, `Chiaro`, `Scuro`) | `Thema` (`Systeem`, `Licht`, `Donker`) |
| `tag` | Short label attached to a message or status badge | `Tag` (n./m., pl. `Tags`) | `étiquette` (f., pl. `étiquettes`) | `etiqueta` (f., pl. `etiquetas`) | `etiqueta` (f., pl. `etiquetas`) | `etichetta` (f., pl. `etichette`) | `tag` (pl. `tags`) |
| `action link` | Tap-through or button URL attached to a message | `Aktionslink` (pl. `Aktionslinks`) | `lien d’action` (pl. `liens d’action`) | `enlace de acción` (pl. `enlaces de acción`) | `link de ação` (pl. `links de ação`) | `link di azione` (pl. `link di azione`) | `actielink` (pl. `actielinks`) |
| `End-to-end encrypted` | Sealed on the sender and opened only on the user’s devices | `Ende-zu-Ende-verschlüsselt` | `Chiffré de bout en bout` | `Cifrado de extremo a extremo` | `Criptografado de ponta a ponta` | `Crittografato end-to-end` | `End-to-end versleuteld` |
| `End-to-end encryption` | Cryptographic model where the server never holds decryption keys | `Ende-zu-Ende-Verschlüsselung` | `Chiffrement de bout en bout` | `Cifrado de extremo a extremo` | `Criptografia de ponta a ponta` | `Crittografia end-to-end` | `End-to-end-encryptie` |
| `pricing` | Pricing section and page title | `Preise` | `Tarifs` | `Precios` | `Preços` | `Prezzi` | `Prijzen` |
| `plan` (`Free`, `Pro`, `Self-hosted`) | Hosting tier on the pricing page | `Tarif` (`Kostenlos`, `Pro`, `Self-Hosted`) | `offre` (`Gratuit`, `Pro`, `Auto-hébergé`) | `plan` (`Gratuito`, `Pro`, `Autoalojado`) | `plano` (`Gratuito`, `Pro`, `Auto-hospedado`) | `piano` (`Gratuito`, `Pro`, `Self-hosted`) | `pakket` (`Gratis`, `Pro`, `Zelf gehost`) |
| `limits` / `daily limit` | Plan quotas and maximum messages accepted per UTC day | `Grenzen` / `Maximum dieses Servers` | `Limites` / `limite quotidienne` | `Límites` / `límite diario` | `Limites` / `limite diário` | `Limiti` / `limite giornaliero` | `Limieten` / `daglimiet` |
| `backup` / `backups` | Server snapshots and deletion retention window | `Backup` / `Backups` | `sauvegarde` / `sauvegardes` | `copia de seguridad` / `copias de seguridad` | `backup` / `backups` | `backup` | `back-up` / `back-ups` |
| `licence` (`third-party licences`, `library`) | Software licence and open-source attributions | `Lizenz` (`Drittanbieter-Lizenzen`, `Bibliothek` / `Bibliotheken`) | `licence` (`licences tierces`, `bibliothèque` / `bibliothèques`) | `licencia` (`licencias de terceros`, `biblioteca` / `bibliotecas`) | `licença` (`licenças de terceiros`, `biblioteca` / `bibliotecas`) | `licenza` (`licenze di terze parti`, `libreria` / `librerie`) | `licentie` (`licenties van derden`, `bibliotheek` / `bibliotheken`) |
| `store` (`Get it on Google Play`, `Download on the App Store`, short: `Google Play`, `App Store`) | Mobile app distribution stores (official badges) | `App-Store` (`Jetzt bei Google Play`, `Laden im App Store`, `Google Play`, `App Store`) | `boutique d’applications` (`Disponible sur Google Play`, `Télécharger dans l’App Store`, `Google Play`, `App Store`) | `tienda de aplicaciones` (`Disponible en Google Play`, `Descárgalo en el App Store`, `Google Play`, `App Store`) | `loja de aplicativos` (`Disponível no Google Play`, `Baixar na App Store`, `Google Play`, `App Store`) | `store` (`Disponibile su Google Play`, `Scarica su App Store`, `Google Play`, `App Store`) | `appstore` (`Ontdek het op Google Play`, `Download in de App Store`, `Google Play`, `App Store`) |
| `available` / `planned` | Plan and feature availability tags | `verfügbar` / `geplant` | `disponible` / `prévu` | `disponible` / `previsto` | `disponível` / `planejado` | `disponibile` / `pianificato` | `beschikbaar` / `gepland` |
| `browser` / `CLI` / `app` | Client kind tags in *Where it runs* | `Browser` / `CLI` / `App` | `navigateur` / `CLI` / `application` | `navegador` / `CLI` / `aplicación` | `navegador` / `CLI` / `aplicativo` | `browser` / `CLI` / `app` | `browser` / `CLI` / `app` |
| `Mobile` / `On mobile` / `a mobile device` | Phone + tablet category across Android, iPhone and iPad | `Mobilgerät` / `Auf Mobilgeräten` / `ein Mobilgerät` | `Mobile` / `Sur mobile` / `un appareil mobile` | `Móvil` / `En el móvil` / `un dispositivo móvil` | `Dispositivos móveis` / `Em dispositivos móveis` / `um dispositivo móvel` | `Mobile` / `Su mobile` / `un dispositivo mobile` | `Mobiel` / `Op mobiel` / `een mobiel apparaat` |
| `read only` | Vault state when decryption works without editing capability | `Nur lesen` | `Lecture seule` | `Solo lectura` | `Somente leitura` | `Sola lettura` | `Alleen-lezen` |
| `with two additional permissions` | Licence clause in About (`about_licence_own`, never translate `PolyForm Strict 1.0.0`) | `mit zwei zusätzlichen Berechtigungen` | `avec deux autorisations supplémentaires` | `con dos permisos adicionales` | `com duas permissões adicionais` | `con due autorizzazioni aggiuntive` | `met twee aanvullende machtigingen` |

### Central & Eastern European (`pl`, `tr`, `ru`, `uk`)

| `en-GB` | `pl` | `tr` | `ru` | `uk` |
| --- | --- | --- | --- | --- |
| `whsp` | `whsp` | `whsp` | `whsp` | `whsp` |
| `account` | `konto` (n., pl. `konta`) | `hesap` (pl. `hesaplar`) | `аккаунт` (m., pl. `аккаунты`) | `акаунт` (m., pl. `акаунти`) |
| `sign in` | `zalogować się` / `Zaloguj się` | `oturum aç` / `Oturum aç` | `войти` / `Войти` | `увійти` / `Увійти` |
| `sign up` / `create an account` | `zarejestrować się` / `Utwórz konto` | `kaydol` / `Hesap oluştur` | `зарегистрироваться` / `Создать аккаунт` | `зареєструватися` / `Створити акаунт` |
| `unlock` | `odblokować` / `Odblokuj` | `kilidi aç` / `Kilidi aç` | `разблокировать` / `Разблокировать` | `розблокувати` / `Розблокувати` |
| `lock` | `zablokować` / `Zablokuj` | `kilitle` / `Kilitle` | `заблокировать` / `Заблокировать` | `заблокувати` / `Заблокувати` |
| `sign out` | `wylogować się` / `Wyloguj się` | `oturumu kapat` / `Oturumu kapat` | `выйти` / `Выйти` | `вийти` / `Вийти` |
| `recover account` | `Odzyskaj konto` | `Hesabı kurtar` | `Восстановить аккаунт` | `Відновити акаунт` |
| `delete account` | `Usuń konto` | `Hesabı sil` | `Удалить аккаунт` | `Видалити акаунт` |
| `password` | `hasło` (n., pl. `hasła`) | `parola` | `пароль` (m., pl. `пароли`) | `пароль` (m., pl. `паролі`) |
| `passphrase` | `hasło frazowe` | `parola cümlesi` | `кодовая фраза` | `кодова фраза` |
| `recovery key` | `klucz odzyskiwania` | `kurtarma anahtarı` | `ключ восстановления` | `ключ відновлення` |
| `vault` | `sejf` (m.) | `kasa` | `хранилище` (n.) | `сховище` (n.) |
| `topic` / `topics` | `temat` (m., pl. `tematy`) | `konu` (pl. `konular`) | `тема` (f., pl. `темы`) | `тема` (f., pl. `теми`) |
| `topic ID` | `ID tematu` | `konu kimliği` | `ID темы` | `ID теми` |
| `mute` / `muted` | `wyciszyć` / `wyciszony` | `sessize al` / `sessizde` | `заглушить` / `заглушена` | `заглушити` / `заглушена` |
| `unmute` | `wyłączyć wyciszenie` | `sessizden çıkar` | `снять заглушение` | `зняти заглушення` |
| `message` | `wiadomość` (f., pl. `wiadomości`) | `ileti` (pl. `iletiler`) | `сообщение` (n., pl. `сообщения`) | `повідомлення` (n., pl. `повідомлення`) |
| `inbox` | `Odebrane` | `Gelen kutusu` | `Входящие` | `Вхідні` |
| `send` | `wysłać` / `Wyślij` | `gönder` / `Gönder` | `отправить` / `Отправить` | `надіслати` / `Надіслати` |
| `seal` / `sealed` | `zapieczętować` / `zapieczętowany` | `mühürle` / `mühürlü` | `запечатать` / `запечатано` | `запечатати` / `запечатане` |
| `sealed topic` | `zapieczętowany temat` (label `Zapieczętowany`) | `mühürlü konu` (label `Mühürlü`) | `запечатанная тема` (label `Запечатанная`) | `запечатана тема` (label `Запечатана`) |
| `webhook` / `webhook topic` | `webhook` (m.), `temat webhook`, `URL webhooka` | `webhook`, `webhook konusu`, `webhook URL’si` | `вебхук` (m.), `тема-вебхук`, `URL вебхука` | `вебхук` (m.), `тема-вебхук`, `URL вебхука` |
| `ciphertext` | `szyfrogram` | `şifreli metin` | `шифротекст` | `шифротекст` |
| `plaintext` | `tekst jawny` | `düz metin` | `открытый текст` | `відкритий текст` |
| `envelope` | `koperta` (f.) | `zarf` | `конверт` (m.) | `конверт` (m.) |
| `publish key` | `klucz publikacji` | `yayınlama anahtarı` | `ключ публикации` | `ключ публікації` |
| `secret key` | `klucz tajny` | `gizli anahtar` | `секретный ключ` | `секретний ключ` |
| `session` | `sesja` (f., pl. `sesje`) | `oturum` (pl. `oturumlar`) | `сеанс` (m., pl. `сеансы`) | `сеанс` (m., pl. `сеанси`) |
| `device` | `urządzenie` (n., pl. `urządzenia`) | `cihaz` (pl. `cihazlar`) | `устройство` (n., pl. `устройства`) | `пристрій` (m., pl. `пристрої`) |
| `pair` | `sparować` | `eşleştir` | `связать` | `пов’язати` |
| `CLI sign-in` | `logowanie CLI` | `CLI oturumu açma` | `вход через CLI` | `вхід через CLI` |
| `approve sign-in` | `Zatwierdź logowanie` | `Oturum açmayı onayla` | `Подтвердить вход` | `Підтвердити вхід` |
| `approval code` (`short code`) | `kod zatwierdzenia` (`kod`) | `onay kodu` (`kod`) | `код подтверждения` (`код`) | `код підтвердження` (`код`) |
| `priority` | `priorytet` | `öncelik` | `приоритет` | `пріоритет` |
| `min` / `low` / `default` / `high` / `max` | `minimalny` / `niski` / `domyślny` / `wysoki` / `maksymalny` (`Priorytet minimalny` … `Priorytet maksymalny`) | `en düşük` / `düşük` / `varsayılan` / `yüksek` / `en yüksek` (`En düşük öncelik` … `En yüksek öncelik`) | `минимальный` / `низкий` / `обычный` / `высокий` / `максимальный` (`Минимальный приоритет` … `Максимальный приоритет`) | `мінімальний` / `низький` / `звичайний` / `високий` / `максимальний` (`Мінімальний пріоритет` … `Максимальний пріоритет`) |
| `lifetime` | `czas przechowywania` (`Przechowuj przez`, `przechowywane …`) | `saklama süresi` (`Şu kadar sakla`, `saklanır …`) | `срок хранения` (`Хранить`, `хранится …`) | `термін зберігання` (`Зберігати`, `зберігається …`) |
| `expires` / `expired` | `wygasa` / `wygasł` | `süresi dolar` / `süresi doldu` | `истекает` / `истёк` | `закінчується` / `закінчився` |
| `relay` | `przekaźnik` (m.) | `aktarıcı` | `ретранслятор` (m.) | `ретранслятор` (m.) |
| `server` | `serwer` (m.) | `sunucu` | `сервер` (m.) | `сервер` (m.) |
| `self-host` / `self-hosting` | `hostować samodzielnie` / `self-hosting` | `kendi sunucunda barındır` / `kendi barındırma` | `разместить у себя` / `селф-хостинг` | `розмістити у себе` / `селф-хостинг` |
| `human check` | `weryfikacja człowieka` | `insan doğrulaması` | `проверка человека` | `перевірка людини` |
| `notification` | `powiadomienie` (n., pl. `powiadomienia`) | `bildirim` (pl. `bildirimler`) | `уведомление` (n., pl. `уведомления`) | `сповіщення` (n., pl. `сповіщення`) |
| `push wake-up` | `sygnał wybudzenia push` (`wybudzać`) | `anlık uyandırma sinyali` (`uyandırmak`) | `push-сигнал пробуждения` (`пробуждать`) | `push-сигнал пробудження` (`пробуджувати`) |
| `theme` (`System`, `Light`, `Dark`) | `Motyw` (`Systemowy`, `Jasny`, `Ciemny`) | `Tema` (`Sistem`, `Açık`, `Koyu`) | `Оформление` (`Системное`, `Светлое`, `Тёмное`) | `Оформлення` (`Системне`, `Світле`, `Темне`) |
| `tag` | `tag` (m., pl. `tagi`) | `etiket` (pl. `etiketler`) | `тег` (m., pl. `теги`) | `теґ` / `тег` (m., pl. `теги`) |
| `action link` | `link akcji` (pl. `linki akcji`) | `eylem bağlantısı` (pl. `eylem bağlantıları`) | `ссылка действия` (pl. `ссылки действий`) | `посилання дії` (pl. `посилання дій`) |
| `End-to-end encrypted` | `Szyfrowane od końca do końca` | `Uçtan uca şifreli` | `Сквозное шифрование` | `Наскрізне шифрування` |
| `End-to-end encryption` | `Szyfrowanie od końca do końca` | `Uçtan uca şifreleme` | `Сквозное шифрование` | `Наскрізне шифрування` |
| `pricing` | `Cennik` | `Fiyatlandırma` | `Тарифы` | `Тарифи` |
| `plan` (`Free`, `Pro`, `Self-hosted`) | `plan` (`Darmowy`, `Pro`, `Własny serwer`) | `plan` (`Ücretsiz`, `Pro`, `Kendi sunucunda`) | `тариф` (`Бесплатный`, `Pro`, `Свой сервер`) | `тариф` (`Безкоштовний`, `Pro`, `Власний сервер`) |
| `limits` / `daily limit` | `Limity` / `limit dzienny` | `Sınırlar` / `günlük sınır` | `Ограничения` / `дневной лимит` | `Обмеження` / `денний ліміт` |
| `backup` / `backups` | `kopia zapasowa` / `kopie zapasowe` | `yedek` / `yedekler` | `резервная копия` / `резервные копии` | `резервна копія` / `резервні копії` |
| `licence` (`third-party licences`, `library`) | `licencja` (`licencje zewnętrzne`, `biblioteka` / `biblioteki`) | `lisans` (`üçüncü taraf lisansları`, `kitaplık` / `kitaplıklar`) | `лицензия` (`сторонние лицензии`, `библиотека` / `библиотеки`) | `ліцензія` (`сторонні ліцензії`, `бібліотека` / `бібліотеки`) |
| `store` (`Get it on Google Play`, `Download on the App Store`, short: `Google Play`, `App Store`) | `sklep z aplikacjami` (`Pobierz z Google Play`, `Pobierz w App Store`, `Google Play`, `App Store`) | `uygulama mağazası` (`Google Play’den edinin`, `App Store’dan indirin`, `Google Play`, `App Store`) | `магазин приложений` (`Доступно в Google Play`, `Загрузите в App Store`, `Google Play`, `App Store`) | `магазин застосунків` (`Завантажити з Google Play`, `Завантажити в App Store`, `Google Play`, `App Store`) |
| `available` / `planned` | `dostępny` / `planowane` | `kullanılabilir` / `planlanıyor` | `доступен` / `планируется` | `доступно` / `заплановано` |
| `browser` / `CLI` / `app` | `przeglądarka` / `CLI` / `aplikacja` | `tarayıcı` / `CLI` / `uygulama` | `браузер` / `CLI` / `приложение` | `браузер` / `CLI` / `застосунок` |
| `Mobile` / `On mobile` / `a mobile device` | `Urządzenia mobilne` / `Na telefonie i tablecie` / `urządzenie mobilne` | `Mobil` / `Mobilde` / `bir mobil cihaz` | `Мобильные` / `На телефоне и планшете` / `мобильное устройство` | `Мобільні` / `На телефоні й планшеті` / `мобільний пристрій` |
| `read only` | `Tylko do odczytu` | `Salt okunur` | `Только чтение` | `Лише читання` |
| `with two additional permissions` | `z dwoma dodatkowymi uprawnieniami` | `iki ek izinle` | `с двумя дополнительными разрешениями` | `з двома додатковими дозволами` |

### East Asian (`ja`, `ko`, `zh-Hans`)

| `en-GB` | `ja` | `ko` | `zh-Hans` |
| --- | --- | --- | --- |
| `whsp` | `whsp` | `whsp` | `whsp` |
| `account` | `アカウント` | `계정` | `账户` |
| `sign in` | `サインイン` | `로그인` | `登录` |
| `sign up` / `create an account` | `新規登録` / `アカウントを作成` | `가입` / `계정 만들기` | `注册` / `创建账户` |
| `unlock` | `ロック解除` | `잠금 해제` | `解锁` |
| `lock` | `ロック` | `잠금` | `锁定` |
| `sign out` | `サインアウト` | `로그아웃` | `退出登录` |
| `recover account` | `アカウントを復元` | `계정 복구` | `恢复账户` |
| `delete account` | `アカウントを削除` | `계정 삭제` | `删除账户` |
| `password` | `パスワード` | `비밀번호` | `密码` |
| `passphrase` | `パスフレーズ` | `암호문구` | `密码短语` |
| `recovery key` | `復元キー` | `복구 키` | `恢复密钥` |
| `vault` | `保管庫` | `금고` | `保险库` |
| `topic` / `topics` | `トピック` | `토픽` | `主题` |
| `topic ID` | `トピック ID` | `토픽 ID` | `主题 ID` |
| `mute` / `muted` | `ミュート` / `ミュート中` | `음소거` / `음소거됨` | `静音` / `已静音` |
| `unmute` | `ミュート解除` | `음소거 해제` | `取消静音` |
| `message` | `メッセージ` | `메시지` | `消息` |
| `inbox` | `受信トレイ` | `받은 메시지` | `收件箱` |
| `send` | `送信` | `보내기` | `发送` |
| `seal` / `sealed` | `封印する` / `封印済み` | `봉인` / `봉인됨` | `封装` / `已封装` |
| `sealed topic` | `封印済みトピック` (label `封印済み`) | `봉인된 토픽` (label `봉인됨`) | `已封装主题` (label `已封装`) |
| `webhook` / `webhook topic` | `Webhook`, `Webhook トピック`, `Webhook URL` | `웹훅`, `웹훅 토픽`, `웹훅 URL` | `Webhook`, `Webhook 主题`, `Webhook URL` |
| `ciphertext` | `暗号文` | `암호문` | `密文` |
| `plaintext` | `平文` | `평문` | `明文` |
| `envelope` | `エンベロープ` | `봉투` | `信封` |
| `publish key` | `送信キー` | `전송 키` | `发送密钥` |
| `secret key` | `秘密キー` | `비밀 키` | `秘密密钥` |
| `session` | `セッション` | `세션` | `会话` |
| `device` | `デバイス` | `기기` | `设备` |
| `pair` | `ペアリングする` | `연결` | `配对` |
| `CLI sign-in` | `CLI サインイン` | `CLI 로그인` | `CLI 登录` |
| `approve sign-in` | `サインインを承認` | `로그인 승인` | `批准登录` |
| `approval code` (`short code`) | `承認コード` (`コード`) | `승인 코드` (`코드`) | `批准码` (`确认码`) |
| `priority` | `優先度` | `우선순위` | `优先级` |
| `min` / `low` / `default` / `high` / `max` | `最低` / `低` / `標準` / `高` / `最高` (`優先度: 最低` … `優先度: 最高`) | `최소` / `낮음` / `기본` / `높음` / `최대` (`최소 우선순위` … `최대 우선순위`) | `最低` / `低` / `默认` / `高` / `最高` (`最低优先级` … `最高优先级`) |
| `lifetime` | `保持期間` (`保持期間`, `… 保持`) | `보관 기간` (`보관 기간`, `… 보관`) | `保留时长` (`保留`, `保留 …`) |
| `expires` / `expired` | `有効期限が切れる` / `期限切れ` | `만료됨` / `만료됨` | `过期` / `已过期` |
| `relay` | `リレー` | `릴레이` | `中继` |
| `server` | `サーバー` | `서버` | `服务器` |
| `self-host` / `self-hosting` | `セルフホスト` / `セルフホスティング` | `셀프 호스팅` | `自托管` |
| `human check` | `セキュリティ確認` | `사람 확인` | `人机验证` |
| `notification` | `通知` | `알림` | `通知` |
| `push wake-up` | `プッシュ起動信号` (`起動する`) | `푸시 깨우기 신호` (`깨우다`) | `推送唤醒信号` (`唤醒`) |
| `theme` (`System`, `Light`, `Dark`) | `テーマ` (`システム`, `ライト`, `ダーク`) | `테마` (`시스템`, `라이트`, `다크`) | `外观` (`跟随系统`, `浅色`, `深色`) |
| `tag` | `タグ` | `태그` | `标签` |
| `action link` | `アクションリンク` | `작업 링크` | `操作链接` |
| `End-to-end encrypted` | `エンドツーエンド暗号化` | `종단간 암호화` | `端到端加密` |
| `End-to-end encryption` | `エンドツーエンド暗号化` | `종단간 암호화` | `端到端加密` |
| `pricing` | `料金` | `요금제` | `定价` |
| `plan` (`Free`, `Pro`, `Self-hosted`) | `プラン` (`無料`, `Pro`, `セルフホスト`) | `요금제` (`무료`, `Pro`, `셀프 호스팅`) | `方案` (`免费版`, `Pro`, `自托管`) |
| `limits` / `daily limit` | `上限` / `1日の上限` | `제한` / `일일 제한` | `限制` / `每日上限` |
| `backup` / `backups` | `バックアップ` | `백업` | `备份` |
| `licence` (`third-party licences`, `library`) | `ライセンス` (`サードパーティライセンス`, `ライブラリ`) | `라이선스` (`서드파티 라이선스`, `라이브러리`) | `许可证` (`第三方许可证`, `库`) |
| `store` (`Get it on Google Play`, `Download on the App Store`, short: `Google Play`, `App Store`) | `アプリストア` (`Google Play で手に入れよう`, `App Store で入手`, `Google Play`, `App Store`) | `앱 스토어` (`Google Play에서 다운로드`, `App Store에서 다운로드`, `Google Play`, `App Store`) | `应用商店` (`前往 Google Play 下载`, `前往 App Store 下载`, `Google Play`, `App Store`) |
| `available` / `planned` | `利用可能` / `予定` | `사용 가능` / `예정` | `现已可用` / `计划中` |
| `browser` / `CLI` / `app` | `ブラウザー` / `CLI` / `アプリ` | `브라우저` / `CLI` / `앱` | `浏览器` / `CLI` / `应用` |
| `Mobile` / `On mobile` / `a mobile device` | `モバイル` / `モバイルで` / `モバイル端末` | `모바일` / `모바일에서` / `모바일 기기` | `移动设备` / `移动端` / `移动设备` |
| `read only` | `読み取り専用` | `읽기 전용` | `只读` |
| `with two additional permissions` | `2 つの追加許諾付き` | `2가지 추가 허용 조건 포함` | `附带两项附加许可` |

## Never translate

Leave these unchanged in every language (and wrap them in `{#code}…{/code}` inputs or `translate="no"` on the web per [docs/LOCALISATION.md](LOCALISATION.md)):

- **Product and reference names:** `whsp` (always lowercase), `ntfy`, `WebCrypto`, `Turnstile`, `Firebase`, `Home Assistant`, `Uptime Kuma`, `Grafana`, `Google Play`, `App Store`, `PolyForm Strict 1.0.0`, platform and package names (`macOS`, `Linux`, `Windows`, `iPhone`, `iPad`, `iOS`, `Android`, `Ubuntu`, `WSL`, `Safari`, `PowerShell`, `Homebrew`, `Docker`, `apt`, `dnf`, `AUR`, `FCM`, `APNs`).
- **CLI commands, subcommands and flags:** `whsp pub`, `whsp sub`, `whsp login`, `whsp logout`, `whsp whoami`, `whsp topics` (`list`, `key`, `add`, `rm`, `mute`, `unmute`), `whsp bridge`, `whsp-server`, and all flags (`--pub`, `--sec`, `--server`, `--title`, `--priority`, `--tag`, `--click`, `--action`, `--ttl`, `--once`, `--limit`, `--json`, `--delete`, `--listen`, `--name`, `--no-browser`, `--force`, `--check`, `--secret`, `--yes`, `--check-push`, `--host`, `--port`, `--help`).
- **Environment variables:** `WHSP_*` (`WHSP_SERVER`, `WHSP_PUB_KEY`, `WHSP_SEC_KEY`, `WHSP_LOG`, `WHSP_HOST`, `WHSP_PORT`, `WHSP_DATA_DIR`, `WHSP_ALLOW_SIGNUP`, `WHSP_TURNSTILE_SITE_KEY`, `WHSP_TURNSTILE_SECRET`, `WHSP_WEB_DIR`, `WHSP_CORS_ORIGINS`, `WHSP_MAX_TTL`, `WHSP_FCM_CREDENTIALS`, `WHSP_FCM_PROJECT`, `WHSP_PUSH_CONTACT`, `WHSP_TRUSTED_PROXIES`, `WHSP_DEBUG_SERVER`), `XDG_CONFIG_HOME`.
- **Key and token prefixes:** `whsp_rec_…`, `whsp_pub_…`, `whsp_sec_…`, `whsp_tok_…`, `whsp_pair_pub_…`, `whsp_pair_sec_…`.
- **Wire, crypto and HTTP identifiers:** `topic_id`, `pbkdf2 · 600k`, `P-256`, `base64url`, `SHA256SUMS`, HTTP headers (`X-Title`, `X-Priority`, `X-Tags`, `X-Click`, `X-Actions`, `X-TTL`), JSON field names, and server error codes (`bad_ttl`, `unknown_topic`, etc.).
- **Routes and URLs:** `/`, `/privacy`, `/terms`, `/delete-account`, `/human-check`, `/app`, `/app/sign-in`, `/app/sign-up`, `/app/recover`, `/app/pair`, `/app/topics`, `/app/account`, `/v1/*`, `whsp.dev`, `https://whsp.dev`, and any `https://…` URL.
- **Email addresses:** `support@whsp.dev` and stand-in addresses (`alice@example.com`, `ada@example.com`).
- **File names and paths:** `session.json`, `publisher.env`, `reader.env`, `whsp.db`, `whsp-recovery-key-*.txt`, `docs/BRIDGE.md`, `~/.config/whsp/session.json`.
- **Native language names in the language switcher:** e.g. `English`, `Deutsch`, `日本語` (marked `translate="no"`).
- **Debug catalogue sample strings:** `sample_*` entries in `mobile/shared/src/commonMain/composeResources/values/strings.xml` stay English.
