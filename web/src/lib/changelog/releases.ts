// Generated from changelog/ by scripts/sync-changelog.mjs. Do not edit by hand: change the JSON and run the script.
export type ChangeKind = 'new' | 'better' | 'fixed';

export interface Change {
	readonly id: string;
	readonly kind: ChangeKind;
	readonly notable: boolean;
}

export interface Release {
	/** The release, named by its date: the web has no version a person sees. */
	readonly id: string;
	readonly date: string;
	readonly changes: readonly Change[];
}

/** The web's releases, newest first. */
export const RELEASES: readonly Release[] = [
	{
		id: '2026-12-08',
		date: '2026-12-08',
		changes: [
			{ id: 'devices-list', kind: 'new', notable: true },
			{ id: 'wording-device-limit', kind: 'fixed', notable: false },
			{ id: 'site-linux-packages', kind: 'better', notable: false },
			{ id: 'form-errors-on-their-field', kind: 'fixed', notable: false },
		],
	},
	{
		id: '2026-12-07',
		date: '2026-12-07',
		changes: [
			{ id: 'web-muted-topics-readable', kind: 'new', notable: true },
			{ id: 'recovery-key-check-row', kind: 'better', notable: false },
			{ id: 'web-footer-everywhere', kind: 'better', notable: false },
			{ id: 'web-sign-in-returns', kind: 'fixed', notable: false },
			{ id: 'wording-several-languages', kind: 'fixed', notable: false },
		],
	},
];

/** Each change's sentence, by locale: every locale has every one. */
export const SENTENCES: Readonly<Record<string, Readonly<Record<string, string>>>> = {
	'en-GB': {
		'devices-list': 'Your account page and the app’s settings now list the devices and browsers getting notifications, their names sealed so only your devices can read them, and when your account is full you can replace the one inactive the longest.',
		'wording-device-limit': 'The notice that your account has reached its limit of devices now says devices, not phones, since tablets count too.',
		'site-linux-packages': 'The website’s Get started shows how to install the CLI on Debian and Ubuntu with apt, on Fedora with dnf and on Arch Linux from the AUR.',
		'form-errors-on-their-field': 'When something you typed won’t do, such as a missing email or a password that’s too short, the message now shows under that field and only that field turns red.',
		'web-muted-topics-readable': 'A muted topic stays readable: pick it in the inbox’s topic filter to see its messages, still without notifications.',
		'recovery-key-check-row': 'Checking your recovery key takes one field, with its button beside it.',
		'web-footer-everywhere': 'Every page of the web app has the website’s footer, with the language switcher, even when you’re signed out.',
		'web-sign-in-returns': 'Signing in takes you back to the page that asked you to, not always to the inbox.',
		'wording-several-languages': 'Clearer wording in several languages, such as a topic’s example message and the name of the light and dark setting.',
	},
	'de': {
		'devices-list': 'Deine Kontoseite und die Einstellungen der App listen jetzt die Geräte und Browser auf, die Benachrichtigungen bekommen, ihre Namen so versiegelt, dass nur deine Geräte sie lesen können, und ist dein Konto voll, kannst du das am längsten inaktive ersetzen.',
		'wording-device-limit': 'Der Hinweis, dass dein Konto die Höchstzahl an Geräten erreicht hat, spricht jetzt von Geräten statt Smartphones, denn Tablets zählen auch.',
		'site-linux-packages': 'Unter „Loslegen“ zeigt die Website, wie du die CLI unter Debian und Ubuntu mit apt, unter Fedora mit dnf und unter Arch Linux aus dem AUR installierst.',
		'form-errors-on-their-field': 'Wenn etwas Eingegebenes nicht passt, etwa eine fehlende E-Mail-Adresse oder ein zu kurzes Passwort, steht die Meldung jetzt unter genau diesem Feld, und nur dieses Feld wird rot.',
		'web-muted-topics-readable': 'Ein stummgeschaltetes Topic bleibt lesbar: Wähle es im Topic-Filter des Posteingangs aus, um seine Nachrichten zu sehen, weiterhin ohne Benachrichtigungen.',
		'recovery-key-check-row': 'Zum Prüfen deines Wiederherstellungsschlüssels genügt ein Feld, mit der Taste daneben.',
		'web-footer-everywhere': 'Jede Seite der Web-App zeigt die Fußzeile der Website mit der Sprachauswahl, auch wenn du abgemeldet bist.',
		'web-sign-in-returns': 'Nach dem Anmelden kommst du zurück auf die Seite, die danach gefragt hat, nicht immer in den Posteingang.',
		'wording-several-languages': 'Klarere Formulierungen in mehreren Sprachen, etwa bei der Beispielnachricht eines Topics und beim Namen der Einstellung für hell und dunkel.',
	},
	'fr': {
		'devices-list': 'La page de votre compte et les réglages de l’app listent désormais les appareils et navigateurs qui reçoivent des notifications, leurs noms scellés pour que seuls vos appareils puissent les lire, et quand votre compte est plein, vous pouvez remplacer celui qui est inactif depuis le plus longtemps.',
		'wording-device-limit': 'Le message indiquant que votre compte a atteint sa limite d’appareils parle désormais d’appareils et non de téléphones, car les tablettes comptent aussi.',
		'site-linux-packages': 'La section Commencer du site montre comment installer la CLI sur Debian et Ubuntu avec apt, sur Fedora avec dnf et sur Arch Linux depuis l’AUR.',
		'form-errors-on-their-field': 'Quand une saisie ne convient pas, comme une adresse e-mail manquante ou un mot de passe trop court, le message s’affiche désormais sous ce champ, et seul ce champ passe en rouge.',
		'web-muted-topics-readable': 'Un sujet en sourdine reste lisible : choisissez-le dans le filtre par sujet de la boîte de réception pour voir ses messages, toujours sans notifications.',
		'recovery-key-check-row': 'Vérifier votre clé de récupération ne demande qu’un champ, avec son bouton à côté.',
		'web-footer-everywhere': 'Chaque page de l’application web affiche le pied de page du site, avec le sélecteur de langue, même lorsque vous êtes déconnecté.',
		'web-sign-in-returns': 'Une fois connecté, vous revenez à la page qui vous l’a demandé, et pas toujours à la boîte de réception.',
		'wording-several-languages': 'Des formulations plus claires dans plusieurs langues, comme le message d’exemple d’un sujet et le nom du réglage clair ou sombre.',
	},
	'es': {
		'devices-list': 'La página de tu cuenta y los ajustes de la app ahora muestran los dispositivos y navegadores que reciben notificaciones, con sus nombres sellados para que solo tus dispositivos puedan leerlos, y cuando tu cuenta está llena puedes reemplazar el que lleva más tiempo inactivo.',
		'wording-device-limit': 'El aviso de que tu cuenta alcanzó su límite de dispositivos ahora dice dispositivos, no teléfonos, porque las tabletas también cuentan.',
		'site-linux-packages': 'La sección Empezar del sitio web muestra cómo instalar la CLI en Debian y Ubuntu con apt, en Fedora con dnf y en Arch Linux desde el AUR.',
		'form-errors-on-their-field': 'Cuando algo que escribiste no sirve, como un correo que falta o una contraseña demasiado corta, el mensaje aparece ahora bajo ese campo y solo ese campo se marca en rojo.',
		'web-muted-topics-readable': 'Un tema silenciado sigue siendo legible: elígelo en el filtro de temas de la bandeja de entrada para ver sus mensajes, todavía sin notificaciones.',
		'recovery-key-check-row': 'Comprobar tu clave de recuperación requiere un solo campo, con su botón al lado.',
		'web-footer-everywhere': 'Todas las páginas de la aplicación web tienen el pie de página del sitio web, con el selector de idioma, incluso cuando no has iniciado sesión.',
		'web-sign-in-returns': 'Al iniciar sesión vuelves a la página que te lo pidió, no siempre a la bandeja de entrada.',
		'wording-several-languages': 'Textos más claros en varios idiomas, como el mensaje de ejemplo de un tema y el nombre del ajuste de claro y oscuro.',
	},
	'pt-BR': {
		'devices-list': 'A página da sua conta e as configurações do app agora listam os dispositivos e navegadores que recebem notificações, com os nomes selados para que só os seus dispositivos possam lê-los, e quando a conta está cheia você pode substituir o que está inativo há mais tempo.',
		'wording-device-limit': 'O aviso de que sua conta atingiu o limite de dispositivos agora fala em dispositivos, não em celulares, porque tablets também contam.',
		'site-linux-packages': 'A seção Começar do site mostra como instalar a CLI no Debian e no Ubuntu com apt, no Fedora com dnf e no Arch Linux pelo AUR.',
		'form-errors-on-their-field': 'Quando algo que você digitou não serve, como um e-mail em branco ou uma senha curta demais, a mensagem agora aparece abaixo desse campo e só ele fica vermelho.',
		'web-muted-topics-readable': 'Um tópico silenciado continua legível: escolha-o no filtro de tópicos da caixa de entrada para ver as mensagens dele, ainda sem notificações.',
		'recovery-key-check-row': 'Conferir sua chave de recuperação usa um único campo, com o botão ao lado.',
		'web-footer-everywhere': 'Todas as páginas do aplicativo web têm o rodapé do site, com o seletor de idioma, mesmo quando você não entrou na conta.',
		'web-sign-in-returns': 'Ao entrar, você volta para a página que pediu isso, e nem sempre para a caixa de entrada.',
		'wording-several-languages': 'Textos mais claros em vários idiomas, como a mensagem de exemplo de um tópico e o nome do ajuste de claro e escuro.',
	},
	'it': {
		'devices-list': 'La pagina del tuo account e le impostazioni dell’app ora elencano i dispositivi e i browser che ricevono notifiche, con i nomi sigillati perché solo i tuoi dispositivi possano leggerli, e quando l’account è pieno puoi sostituire quello inattivo da più tempo.',
		'wording-device-limit': 'L’avviso che il tuo account ha raggiunto il limite di dispositivi ora dice dispositivi, non telefoni, perché contano anche i tablet.',
		'site-linux-packages': 'La sezione Inizia del sito mostra come installare la CLI su Debian e Ubuntu con apt, su Fedora con dnf e su Arch Linux da AUR.',
		'form-errors-on-their-field': 'Quando qualcosa che hai scritto non va, come un’email mancante o una password troppo corta, il messaggio ora compare sotto quel campo e solo quel campo diventa rosso.',
		'web-muted-topics-readable': 'Un topic silenziato resta leggibile: sceglilo nel filtro per topic della posta in arrivo per vederne i messaggi, sempre senza notifiche.',
		'recovery-key-check-row': 'Per verificare la tua chiave di recupero basta un campo, con il suo pulsante accanto.',
		'web-footer-everywhere': 'Ogni pagina dell’app web ha il piè di pagina del sito, con il selettore della lingua, anche quando non hai effettuato l’accesso.',
		'web-sign-in-returns': 'Dopo l’accesso torni alla pagina che te lo ha chiesto, non sempre alla posta in arrivo.',
		'wording-several-languages': 'Testi più chiari in diverse lingue, come il messaggio di esempio di un topic e il nome dell’impostazione chiaro e scuro.',
	},
	'nl': {
		'devices-list': 'Je accountpagina en de instellingen van de app tonen nu de apparaten en browsers die meldingen krijgen, met hun namen verzegeld zodat alleen jouw apparaten ze kunnen lezen, en als je account vol is, kun je het apparaat vervangen dat het langst inactief is.',
		'wording-device-limit': 'De melding dat je account het maximum aantal apparaten heeft bereikt, spreekt nu van apparaten in plaats van telefoons, want tablets tellen ook mee.',
		'site-linux-packages': 'Aan de slag op de website laat zien hoe je de CLI installeert op Debian en Ubuntu met apt, op Fedora met dnf en op Arch Linux uit de AUR.',
		'form-errors-on-their-field': 'Klopt iets wat je hebt ingevuld niet, zoals een ontbrekend e-mailadres of een te kort wachtwoord, dan staat de melding nu onder dat veld en wordt alleen dat veld rood.',
		'web-muted-topics-readable': 'Een gedempt topic blijft leesbaar: kies het in het topicfilter van Postvak IN om de berichten te zien, nog steeds zonder meldingen.',
		'recovery-key-check-row': 'Je herstelsleutel controleren gaat met één veld, met de knop ernaast.',
		'web-footer-everywhere': 'Elke pagina van de webapp heeft de footer van de website, met de taalkeuze, ook als je bent uitgelogd.',
		'web-sign-in-returns': 'Na het inloggen kom je terug op de pagina die erom vroeg, niet altijd in Postvak IN.',
		'wording-several-languages': 'Duidelijkere teksten in meerdere talen, zoals het voorbeeldbericht van een topic en de naam van de instelling voor licht en donker.',
	},
	'pl': {
		'devices-list': 'Strona konta i ustawienia aplikacji pokazują teraz urządzenia i przeglądarki, które dostają powiadomienia, z nazwami zapieczętowanymi tak, że odczytają je tylko twoje urządzenia, a gdy konto jest pełne, możesz zastąpić to nieaktywne najdłużej.',
		'wording-device-limit': 'Komunikat o osiągnięciu limitu urządzeń na koncie mówi teraz o urządzeniach, a nie o telefonach, bo tablety też się liczą.',
		'site-linux-packages': 'Sekcja Zacznij na stronie pokazuje, jak zainstalować CLI na Debianie i Ubuntu przez apt, na Fedorze przez dnf i na Arch Linux z AUR.',
		'form-errors-on-their-field': 'Gdy coś, co wpisano, się nie nadaje, na przykład brakuje adresu e-mail albo hasło jest za krótkie, komunikat pojawia się teraz pod tym polem i tylko ono zmienia kolor na czerwony.',
		'web-muted-topics-readable': 'Wyciszony temat da się czytać: wybierz go w filtrze tematów w Odebranych, aby zobaczyć jego wiadomości, nadal bez powiadomień.',
		'recovery-key-check-row': 'Sprawdzenie klucza odzyskiwania wymaga jednego pola, z przyciskiem obok.',
		'web-footer-everywhere': 'Każda strona aplikacji webowej ma stopkę strony internetowej z przełącznikiem języka, nawet gdy jesteś wylogowany.',
		'web-sign-in-returns': 'Po zalogowaniu wracasz na stronę, która o to poprosiła, nie zawsze do Odebranych.',
		'wording-several-languages': 'Jaśniejsze teksty w kilku językach, np. przykładowa wiadomość tematu i nazwa ustawienia jasnego i ciemnego wyglądu.',
	},
	'tr': {
		'devices-list': 'Hesap sayfan ve uygulamanın ayarları artık bildirim alan cihazları ve tarayıcıları listeliyor, adları yalnızca senin cihazlarının okuyabileceği şekilde mühürlü ve hesabın dolduğunda en uzun süredir etkin olmayanı değiştirebilirsin.',
		'wording-device-limit': 'Hesabının cihaz sınırına ulaştığını söyleyen mesaj artık telefon değil cihaz diyor, çünkü tabletler de sayılıyor.',
		'site-linux-packages': 'Web sitesindeki Başlarken bölümü, CLI’ı Debian ve Ubuntu’da apt ile, Fedora’da dnf ile ve Arch Linux’ta AUR’dan nasıl kuracağını gösterir.',
		'form-errors-on-their-field': 'Yazdığın bir şey uygun olmadığında, örneğin e-posta boş kaldığında ya da parola çok kısa olduğunda, mesaj artık o alanın altında görünüyor ve yalnızca o alan kırmızı oluyor.',
		'web-muted-topics-readable': 'Sessize alınan bir konu okunabilir kalır: iletilerini görmek için onu gelen kutusunun konu filtresinde seç, yine bildirim olmadan.',
		'recovery-key-check-row': 'Kurtarma anahtarını doğrulamak tek bir alanla olur, düğmesi hemen yanında.',
		'web-footer-everywhere': 'Web uygulamasının her sayfasında, oturumun kapalıyken bile, dil seçiciyle birlikte web sitesinin alt bilgisi var.',
		'web-sign-in-returns': 'Oturum açtıktan sonra bunu isteyen sayfaya dönersin, her zaman gelen kutusuna değil.',
		'wording-several-languages': 'Birkaç dilde daha anlaşılır ifadeler: örneğin bir konunun örnek iletisi ve açık/koyu ayarının adı.',
	},
	'ru': {
		'devices-list': 'Страница аккаунта и настройки приложения теперь показывают устройства и браузеры, которые получают уведомления, их названия запечатаны, чтобы прочитать их могли только ваши устройства, а когда аккаунт заполнен, можно заменить то, что неактивно дольше всех.',
		'wording-device-limit': 'Сообщение о том, что в аккаунте достигнут предел устройств, теперь говорит об устройствах, а не о телефонах: планшеты тоже считаются.',
		'site-linux-packages': 'Раздел «Начало работы» на сайте показывает, как установить CLI в Debian и Ubuntu через apt, в Fedora через dnf и в Arch Linux из AUR.',
		'form-errors-on-their-field': 'Если введённое не подходит, например не указан email или пароль слишком короткий, сообщение теперь появляется под этим полем, и красным выделяется только оно.',
		'web-muted-topics-readable': 'Заглушенная тема остаётся доступной для чтения: выберите её в фильтре тем во «Входящих», чтобы увидеть её сообщения, по-прежнему без уведомлений.',
		'recovery-key-check-row': 'Для проверки ключа восстановления нужно одно поле с кнопкой рядом.',
		'web-footer-everywhere': 'На каждой странице веб-приложения есть футер сайта с переключателем языка, даже когда вы не вошли в аккаунт.',
		'web-sign-in-returns': 'После входа вы возвращаетесь на страницу, которая его запросила, а не обязательно во «Входящие».',
		'wording-several-languages': 'Более понятные формулировки на нескольких языках, например в примере сообщения темы и в названии настройки светлого и тёмного оформления.',
	},
	'uk': {
		'devices-list': 'Сторінка акаунта й налаштування застосунку тепер показують пристрої та браузери, що отримують сповіщення, їхні назви запечатано, щоб прочитати їх могли лише ваші пристрої, а коли акаунт заповнено, можна замінити той, що найдовше неактивний.',
		'wording-device-limit': 'Повідомлення про те, що в акаунті досягнуто межі пристроїв, тепер говорить про пристрої, а не про телефони: планшети теж рахуються.',
		'site-linux-packages': 'Розділ «Початок роботи» на сайті показує, як установити CLI в Debian і Ubuntu через apt, у Fedora через dnf і в Arch Linux з AUR.',
		'form-errors-on-their-field': 'Якщо введене не підходить, наприклад не вказано електронну пошту або пароль закороткий, повідомлення тепер з’являється під цим полем, і червоним стає лише воно.',
		'web-muted-topics-readable': 'Заглушена тема залишається доступною для читання: виберіть її у фільтрі тем у «Вхідних», щоб побачити її повідомлення, як і раніше без сповіщень.',
		'recovery-key-check-row': 'Для перевірки ключа відновлення потрібне одне поле з кнопкою поруч.',
		'web-footer-everywhere': 'На кожній сторінці вебзастосунку є футер сайту з перемикачем мови, навіть коли ви не ввійшли в акаунт.',
		'web-sign-in-returns': 'Після входу ви повертаєтеся на сторінку, яка його запросила, а не обов’язково у «Вхідні».',
		'wording-several-languages': 'Зрозуміліші формулювання кількома мовами, наприклад у прикладі повідомлення теми та в назві налаштування світлого й темного оформлення.',
	},
	'ja': {
		'devices-list': 'アカウントページとアプリの設定に、通知を受け取るデバイスとブラウザが一覧表示されるようになりました。名前は封印され、あなたのデバイスだけが読めます。アカウントが上限に達したときは、最も長く使われていないものを置き換えられます。',
		'wording-device-limit': 'アカウントのデバイス上限に達したときのメッセージは、タブレットも含まれるため「スマートフォン」ではなく「デバイス」と表示するようになりました。',
		'site-linux-packages': 'Web サイトの「はじめに」で、Debian と Ubuntu では apt、Fedora では dnf、Arch Linux では AUR から CLI をインストールする方法を案内するようになりました。',
		'form-errors-on-their-field': 'メールアドレスの入力漏れや短すぎるパスワードなど、入力内容に問題があるときは、そのフィールドの下にメッセージが表示され、そのフィールドだけが赤くなるようになりました。',
		'web-muted-topics-readable': 'ミュート中のトピックも、受信トレイのトピックの絞り込みで選べば、通知なしのままメッセージを読めます。',
		'recovery-key-check-row': '復元キーの確認は 1 つの入力欄で済み、ボタンはそのすぐ横にあります。',
		'web-footer-everywhere': 'ウェブアプリのどのページにも、サインアウト中でも、言語の切り替えを含むウェブサイトのフッターが表示されます。',
		'web-sign-in-returns': 'サインインすると、常に受信トレイに戻るのではなく、サインインを求めたページに戻ります。',
		'wording-several-languages': 'トピックのメッセージ例や、ライト／ダーク設定の名前など、いくつかの言語で表現をわかりやすくしました。',
	},
	'ko': {
		'devices-list': '계정 페이지와 앱 설정에 알림을 받는 기기와 브라우저가 표시되며, 이름은 봉인되어 내 기기만 읽을 수 있고, 계정이 가득 차면 가장 오래 활동하지 않은 기기를 바꿀 수 있어요.',
		'wording-device-limit': '태블릿도 포함되므로 계정의 기기 한도에 도달했다는 안내가 이제 휴대폰이 아니라 기기라고 말해요.',
		'site-linux-packages': '웹사이트의 시작하기에서 Debian과 Ubuntu는 apt로, Fedora는 dnf로, Arch Linux는 AUR에서 CLI를 설치하는 방법을 안내해요.',
		'form-errors-on-their-field': '이메일을 비워 두었거나 비밀번호가 너무 짧은 등 입력한 내용에 문제가 있으면, 이제 해당 필드 아래에 메시지가 표시되고 그 필드만 빨간색으로 바뀝니다.',
		'web-muted-topics-readable': '음소거된 토픽도 받은 메시지의 토픽 필터에서 선택하면 메시지를 읽을 수 있어요. 알림은 계속 오지 않아요.',
		'recovery-key-check-row': '복구 키 확인은 입력란 하나로 끝나고, 버튼은 바로 옆에 있어요.',
		'web-footer-everywhere': '로그아웃한 상태에서도 웹 앱의 모든 페이지에 언어 선택기가 포함된 웹사이트 바닥글이 표시돼요.',
		'web-sign-in-returns': '로그인하면 항상 받은 메시지로 가는 대신 로그인을 요청한 페이지로 돌아가요.',
		'wording-several-languages': '토픽의 예시 메시지, 밝은/어두운 설정의 이름 등 여러 언어의 표현을 더 알기 쉽게 다듬었어요.',
	},
	'zh-Hans': {
		'devices-list': '账户页面和应用设置现在会列出接收通知的设备和浏览器，它们的名称经过密封，只有你的设备能读取；账户已满时，你可以替换不活跃时间最长的那一个。',
		'wording-device-limit': '账户设备数达到上限时的提示现在写的是“设备”而不是“手机”，因为平板电脑也算在内。',
		'site-linux-packages': '网站的“开始使用”现在介绍如何在 Debian 和 Ubuntu 上用 apt、在 Fedora 上用 dnf、在 Arch Linux 上从 AUR 安装 CLI。',
		'form-errors-on-their-field': '当你输入的内容有问题时，例如没有填写邮箱或密码太短，提示现在会显示在该字段下方，并且只有该字段会变红。',
		'web-muted-topics-readable': '已静音的主题仍可阅读：在收件箱的主题筛选中选择它即可查看其消息，依然不会通知。',
		'recovery-key-check-row': '校验恢复密钥只需一个输入框，按钮就在旁边。',
		'web-footer-everywhere': 'Web 应用的每个页面都带有网站页脚和语言切换器，即使你未登录也是如此。',
		'web-sign-in-returns': '登录后会回到要求你登录的页面，而不总是回到收件箱。',
		'wording-several-languages': '优化了多种语言的表述，例如主题的示例消息和浅色/深色设置的名称。',
	},
};
