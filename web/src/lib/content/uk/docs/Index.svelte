<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp доставляє сповіщення з машин, які виконують роботу, на пристрої, що завжди з вами, і запечатує їх так, що сервер
	посередині не може їх прочитати. Ви тут уперше? <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>Швидкий старт</a> займе дві хвилини: акаунт, CLI і перше повідомлення.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Робота з CLI</strong></a>: встановлення, вхід на машині,
		створення тем, надсилання зі скриптів, cron і CI та читання в терміналі.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Власний сервер</strong></a>: той самий сервер,
		що працює на whsp.dev, на вашій машині з Linux і з вашими лімітами.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}>
			<strong>Як ваші повідомлення лишаються приватними</strong>
		</a>: що запечатується і де, що бачить сервер і чого він не бачить ніколи, простими словами.
	</li>
</ul>
