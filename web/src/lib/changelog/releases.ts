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
		'web-muted-topics-readable': 'A muted topic stays readable: pick it in the inbox’s topic filter to see its messages, still without notifications.',
		'recovery-key-check-row': 'Checking your recovery key takes one field, with its button beside it.',
		'web-footer-everywhere': 'Every page of the web app has the website’s footer, with the language switcher, even when you’re signed out.',
		'web-sign-in-returns': 'Signing in takes you back to the page that asked you to, not always to the inbox.',
		'wording-several-languages': 'Clearer wording in several languages, such as a topic’s example message and the name of the light and dark setting.',
	},
	'de': {
		'web-muted-topics-readable': 'Ein stummgeschaltetes Topic bleibt lesbar: Wähle es im Topic-Filter des Posteingangs aus, um seine Nachrichten zu sehen, weiterhin ohne Benachrichtigungen.',
		'recovery-key-check-row': 'Zum Prüfen deines Wiederherstellungsschlüssels genügt ein Feld, mit der Taste daneben.',
		'web-footer-everywhere': 'Jede Seite der Web-App zeigt die Fußzeile der Website mit der Sprachauswahl, auch wenn du abgemeldet bist.',
		'web-sign-in-returns': 'Nach dem Anmelden kommst du zurück auf die Seite, die danach gefragt hat, nicht immer in den Posteingang.',
		'wording-several-languages': 'Klarere Formulierungen in mehreren Sprachen, etwa bei der Beispielnachricht eines Topics und beim Namen der Einstellung für hell und dunkel.',
	},
	'fr': {
		'web-muted-topics-readable': 'Un sujet en sourdine reste lisible : choisissez-le dans le filtre par sujet de la boîte de réception pour voir ses messages, toujours sans notifications.',
		'recovery-key-check-row': 'Vérifier votre clé de récupération ne demande qu’un champ, avec son bouton à côté.',
		'web-footer-everywhere': 'Chaque page de l’application web affiche le pied de page du site, avec le sélecteur de langue, même lorsque vous êtes déconnecté.',
		'web-sign-in-returns': 'Une fois connecté, vous revenez à la page qui vous l’a demandé, et pas toujours à la boîte de réception.',
		'wording-several-languages': 'Des formulations plus claires dans plusieurs langues, comme le message d’exemple d’un sujet et le nom du réglage clair ou sombre.',
	},
	'es': {
		'web-muted-topics-readable': 'Un tema silenciado sigue siendo legible: elígelo en el filtro de temas de la bandeja de entrada para ver sus mensajes, todavía sin notificaciones.',
		'recovery-key-check-row': 'Comprobar tu clave de recuperación requiere un solo campo, con su botón al lado.',
		'web-footer-everywhere': 'Todas las páginas de la aplicación web tienen el pie de página del sitio web, con el selector de idioma, incluso cuando no has iniciado sesión.',
		'web-sign-in-returns': 'Al iniciar sesión vuelves a la página que te lo pidió, no siempre a la bandeja de entrada.',
		'wording-several-languages': 'Textos más claros en varios idiomas, como el mensaje de ejemplo de un tema y el nombre del ajuste de claro y oscuro.',
	},
	'pt-BR': {
		'web-muted-topics-readable': 'Um tópico silenciado continua legível: escolha-o no filtro de tópicos da caixa de entrada para ver as mensagens dele, ainda sem notificações.',
		'recovery-key-check-row': 'Conferir sua chave de recuperação usa um único campo, com o botão ao lado.',
		'web-footer-everywhere': 'Todas as páginas do aplicativo web têm o rodapé do site, com o seletor de idioma, mesmo quando você não entrou na conta.',
		'web-sign-in-returns': 'Ao entrar, você volta para a página que pediu isso, e nem sempre para a caixa de entrada.',
		'wording-several-languages': 'Textos mais claros em vários idiomas, como a mensagem de exemplo de um tópico e o nome do ajuste de claro e escuro.',
	},
	'it': {
		'web-muted-topics-readable': 'Un topic silenziato resta leggibile: sceglilo nel filtro per topic della posta in arrivo per vederne i messaggi, sempre senza notifiche.',
		'recovery-key-check-row': 'Per verificare la tua chiave di recupero basta un campo, con il suo pulsante accanto.',
		'web-footer-everywhere': 'Ogni pagina dell’app web ha il piè di pagina del sito, con il selettore della lingua, anche quando non hai effettuato l’accesso.',
		'web-sign-in-returns': 'Dopo l’accesso torni alla pagina che te lo ha chiesto, non sempre alla posta in arrivo.',
		'wording-several-languages': 'Testi più chiari in diverse lingue, come il messaggio di esempio di un topic e il nome dell’impostazione chiaro e scuro.',
	},
	'nl': {
		'web-muted-topics-readable': 'Een gedempt topic blijft leesbaar: kies het in het topicfilter van Postvak IN om de berichten te zien, nog steeds zonder meldingen.',
		'recovery-key-check-row': 'Je herstelsleutel controleren gaat met één veld, met de knop ernaast.',
		'web-footer-everywhere': 'Elke pagina van de webapp heeft de footer van de website, met de taalkeuze, ook als je bent uitgelogd.',
		'web-sign-in-returns': 'Na het inloggen kom je terug op de pagina die erom vroeg, niet altijd in Postvak IN.',
		'wording-several-languages': 'Duidelijkere teksten in meerdere talen, zoals het voorbeeldbericht van een topic en de naam van de instelling voor licht en donker.',
	},
	'pl': {
		'web-muted-topics-readable': 'Wyciszony temat da się czytać: wybierz go w filtrze tematów w Odebranych, aby zobaczyć jego wiadomości, nadal bez powiadomień.',
		'recovery-key-check-row': 'Sprawdzenie klucza odzyskiwania wymaga jednego pola, z przyciskiem obok.',
		'web-footer-everywhere': 'Każda strona aplikacji webowej ma stopkę strony internetowej z przełącznikiem języka, nawet gdy jesteś wylogowany.',
		'web-sign-in-returns': 'Po zalogowaniu wracasz na stronę, która o to poprosiła, nie zawsze do Odebranych.',
		'wording-several-languages': 'Jaśniejsze teksty w kilku językach, np. przykładowa wiadomość tematu i nazwa ustawienia jasnego i ciemnego wyglądu.',
	},
	'tr': {
		'web-muted-topics-readable': 'Sessize alınan bir konu okunabilir kalır: iletilerini görmek için onu gelen kutusunun konu filtresinde seç, yine bildirim olmadan.',
		'recovery-key-check-row': 'Kurtarma anahtarını doğrulamak tek bir alanla olur, düğmesi hemen yanında.',
		'web-footer-everywhere': 'Web uygulamasının her sayfasında, oturumun kapalıyken bile, dil seçiciyle birlikte web sitesinin alt bilgisi var.',
		'web-sign-in-returns': 'Oturum açtıktan sonra bunu isteyen sayfaya dönersin, her zaman gelen kutusuna değil.',
		'wording-several-languages': 'Birkaç dilde daha anlaşılır ifadeler: örneğin bir konunun örnek iletisi ve açık/koyu ayarının adı.',
	},
	'ru': {
		'web-muted-topics-readable': 'Заглушенная тема остаётся доступной для чтения: выберите её в фильтре тем во «Входящих», чтобы увидеть её сообщения, по-прежнему без уведомлений.',
		'recovery-key-check-row': 'Для проверки ключа восстановления нужно одно поле с кнопкой рядом.',
		'web-footer-everywhere': 'На каждой странице веб-приложения есть футер сайта с переключателем языка, даже когда вы не вошли в аккаунт.',
		'web-sign-in-returns': 'После входа вы возвращаетесь на страницу, которая его запросила, а не обязательно во «Входящие».',
		'wording-several-languages': 'Более понятные формулировки на нескольких языках, например в примере сообщения темы и в названии настройки светлого и тёмного оформления.',
	},
	'uk': {
		'web-muted-topics-readable': 'Заглушена тема залишається доступною для читання: виберіть її у фільтрі тем у «Вхідних», щоб побачити її повідомлення, як і раніше без сповіщень.',
		'recovery-key-check-row': 'Для перевірки ключа відновлення потрібне одне поле з кнопкою поруч.',
		'web-footer-everywhere': 'На кожній сторінці вебзастосунку є футер сайту з перемикачем мови, навіть коли ви не ввійшли в акаунт.',
		'web-sign-in-returns': 'Після входу ви повертаєтеся на сторінку, яка його запросила, а не обов’язково у «Вхідні».',
		'wording-several-languages': 'Зрозуміліші формулювання кількома мовами, наприклад у прикладі повідомлення теми та в назві налаштування світлого й темного оформлення.',
	},
	'ja': {
		'web-muted-topics-readable': 'ミュート中のトピックも、受信トレイのトピックの絞り込みで選べば、通知なしのままメッセージを読めます。',
		'recovery-key-check-row': '復元キーの確認は 1 つの入力欄で済み、ボタンはそのすぐ横にあります。',
		'web-footer-everywhere': 'ウェブアプリのどのページにも、サインアウト中でも、言語の切り替えを含むウェブサイトのフッターが表示されます。',
		'web-sign-in-returns': 'サインインすると、常に受信トレイに戻るのではなく、サインインを求めたページに戻ります。',
		'wording-several-languages': 'トピックのメッセージ例や、ライト／ダーク設定の名前など、いくつかの言語で表現をわかりやすくしました。',
	},
	'ko': {
		'web-muted-topics-readable': '음소거된 토픽도 받은 메시지의 토픽 필터에서 선택하면 메시지를 읽을 수 있어요. 알림은 계속 오지 않아요.',
		'recovery-key-check-row': '복구 키 확인은 입력란 하나로 끝나고, 버튼은 바로 옆에 있어요.',
		'web-footer-everywhere': '로그아웃한 상태에서도 웹 앱의 모든 페이지에 언어 선택기가 포함된 웹사이트 바닥글이 표시돼요.',
		'web-sign-in-returns': '로그인하면 항상 받은 메시지로 가는 대신 로그인을 요청한 페이지로 돌아가요.',
		'wording-several-languages': '토픽의 예시 메시지, 밝은/어두운 설정의 이름 등 여러 언어의 표현을 더 알기 쉽게 다듬었어요.',
	},
	'zh-Hans': {
		'web-muted-topics-readable': '已静音的主题仍可阅读：在收件箱的主题筛选中选择它即可查看其消息，依然不会通知。',
		'recovery-key-check-row': '校验恢复密钥只需一个输入框，按钮就在旁边。',
		'web-footer-everywhere': 'Web 应用的每个页面都带有网站页脚和语言切换器，即使你未登录也是如此。',
		'web-sign-in-returns': '登录后会回到要求你登录的页面，而不总是回到收件箱。',
		'wording-several-languages': '优化了多种语言的表述，例如主题的示例消息和浅色/深色设置的名称。',
	},
};
