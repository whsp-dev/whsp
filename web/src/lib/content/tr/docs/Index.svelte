<script lang="ts">
	import { siteHref } from '$lib/site/href';

	// The landing's quick start, in the page's language.
	const quickStart = `${siteHref('/')}#start`;
</script>

<p>
	whsp, bildirimleri işi yapan makinelerden yanında taşıdığın cihazlara, aradaki sunucunun okuyamayacağı şekilde
	mühürlenmiş olarak gönderir. Yeni misin? <!-- eslint-disable-next-line svelte/no-navigation-without-resolve -- siteHref resolved it; the fragment is the section. -->
	<a class="link-quiet" href={quickStart}>Hızlı başlangıç</a> iki dakika sürer: bir hesap, CLI ve ilk ileti.
</p>

<ul>
	<li>
		<a class="link-quiet" href={siteHref('/docs/cli')}><strong>CLI’ı kullanmak</strong></a>: kur, bir makinede oturum
		aç, konular oluştur, betiklerden, cron’dan ve CI’dan gönder, terminalde oku.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/self-hosting')}><strong>Kendi sunucunu çalıştırmak</strong></a>:
		whsp.dev’in çalıştırdığı sunucunun aynısı, kendi Linux makinende, kendi sınırlarınla.
	</li>
	<li>
		<a class="link-quiet" href={siteHref('/docs/security')}><strong>İletilerin nasıl gizli kalır</strong></a>: neyin
		nerede mühürlendiği, sunucunun neyi gördüğü ve neyi asla görmediği, sade bir dille.
	</li>
</ul>
