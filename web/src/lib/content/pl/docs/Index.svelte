<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp wysyła powiadomienia z maszyn, które wykonują pracę, na urządzenia, które masz przy sobie, zapieczętowane tak, że
	serwer pośrodku nie może ich przeczytać. Jesteś tu pierwszy raz? <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>Szybki start</a> zajmuje dwie minuty: konto, CLI, pierwsza wiadomość.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>Korzystanie z CLI</strong></a>: zainstaluj je, zaloguj
		maszynę, twórz tematy, wysyłaj ze skryptów, crona i CI oraz czytaj w terminalu.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Własny serwer</strong></a>: ten sam serwer, na
		którym działa whsp.dev, na twojej maszynie z Linuksem, z twoimi limitami.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}>
			<strong>Jak twoje wiadomości pozostają prywatne</strong>
		</a>: co jest pieczętowane i gdzie, co widzi serwer, a czego nigdy, prostymi słowami.
	</li>
</ul>
