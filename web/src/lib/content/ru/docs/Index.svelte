<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp доставляет уведомления с машин, которые делают работу, на устройства, которые всегда с вами, и запечатывает их
	так, что сервер посередине не может их прочитать. Впервые здесь? <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>Быстрый старт</a> займёт две минуты: аккаунт, CLI и первое сообщение.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Работа с CLI</strong></a>: установка, вход на машине,
		создание тем, отправка из скриптов, cron и CI и чтение в терминале.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Собственный сервер</strong></a>: тот же сервер,
		что работает на whsp.dev, на вашей машине с Linux и с вашими лимитами.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>Как ваши сообщения остаются приватными</strong></a>:
		что запечатывается и где, что видит сервер и чего он не видит никогда, простыми словами.
	</li>
</ul>
