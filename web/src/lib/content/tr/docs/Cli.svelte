<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import {
		APT_INSTALL,
		AUR_BINARY,
		BREW_INSTALL,
		DNF_INSTALL,
		LINUX_ARCHIVE_INSTALL,
		MAC_ARCHIVE_INSTALL
	} from '$lib/site/project';
	import { siteHref } from '$lib/site/href';

	// The CLI, from installing it to the bridge. Every fact here comes from README.md (CLI) and docs/BRIDGE.md: change this page
	// with them. The install commands are the landing's (src/lib/site/project.ts), so both follow each release.
	const topicCommands = 'whsp topics add backups\nwhsp topics\nwhsp topics mute backups\nwhsp topics rm backups';
	const sendCommands = 'whsp pub backups "nightly done"\ndf -h / | whsp pub alerts --title Disk --priority high';
	const serverCommands = 'set -a; . ./backups.env; set +a\nwhsp pub "nightly done"';
	const webhookCommands = 'whsp topics add door --webhook\nwhsp topics url door';
</script>

<p>
	Betiklerden, cron’dan ve CI’dan gönder, terminalde oku. CLI macOS’ta (Apple silicon) ve Linux’ta (x64 ve arm64)
	çalışır; Windows’ta web uygulamasını kullan ya da Linux CLI’ını WSL içinde çalıştır.
</p>

<h2 id="install">Kurulum</h2>
<h3>macOS ya da Homebrew ile Linux</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Homebrew komutunu kopyala" /></div>
<h3>Debian ve Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="apt komutlarını kopyala" /></div>
<h3>Fedora, RHEL, Rocky Linux ve AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="dnf komutlarını kopyala" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="AUR komutunu kopyala" /></div>
<h3>Diğer her şey: sürüm arşivi</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Linux arşivi komutlarını kopyala" /></div>
<p>Homebrew olmayan bir Mac’te:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="macOS arşivi komutlarını kopyala" /></div>

<h2 id="sign-in">Oturum açma</h2>
<p>
	<code>whsp login</code> bir bağlantı yazdırır ve onu açmayı dener. Bağlantıyı web uygulamasında oturum açtığın yerde
	aç, kodun eşleştiğini kontrol et ve onayla: terminale hiçbir parola yazılmaz. <code>whsp whoami</code> bu makinenin
	hangi hesapta ve hangi sunucuda oturum açtığını söyler, <code>whsp logout</code> ise makinenin oturumunu kapatır.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Oturum açma komutunu kopyala" /></div>

<h2 id="topics">Konular</h2>
<p>
	Konu, iletilerin gittiği yerdir: biri yedekler için, biri ön kapı için. Konular kasanda durur, bu yüzden oturum
	açtığın her cihazda bulunurlar.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Konu komutlarını kopyala" />
</div>
<p>
	Sessize alınan bir konu her cihazda konu verilmeden çalıştırılan <code>whsp sub</code>’ın, gelen kutusundaki “Sessizde
	olmayan tümü” görünümünün ve bildirimlerin dışında kalır; iletileri yine de gelir. Bir konuyu kaldırmak iletilerini
	sunucudan siler ve anahtarlarını geçersiz kılar.
</p>

<h2 id="send">Gönderme</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Gönderme komutlarını kopyala" />
</div>
<p>İleti verilmezse <code>pub</code> onu girdisinden okur.</p>
<TableScroll label="whsp pub seçenekleri">
	<table>
		<thead>
			<tr><th scope="col">Seçenek</th><th scope="col">Ne yapar</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Metnin üstünde bir başlık</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					<code>1</code> ile <code>5</code> arası ya da <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Etiketler: seçeneği tekrarla ya da etiketleri virgülle ayır</td></tr>
			<tr><td><code>--click</code></td><td>Bildirimin açtığı bir bağlantı</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Bir bağlantı açan düğme, en fazla üç tane</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Sunucunun iletiyi ne kadar sakladığı: <code>1h</code> ile <code>7d</code> arası, aksini belirtmezsen
					<code>3d</code>. Bir sunucu hiçbir şeyi izin verdiğinden uzun saklamaz ve <code>pub</code> sürenin ne zaman dolacağını
					söyler.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Bir sunucudan, cron’dan ya da CI’dan</h2>
<p>
	Yalnızca gönderen bir makinenin hesabına ihtiyacı yoktur: ona konunun <strong>yayınlama anahtarını</strong> ver; bu anahtarla
	o konuya gönderebilir ama konuyu okuyamaz. Kendi makinende:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Yayınlama anahtarı komutunu kopyala" />
</div>
<p>
	Sonra dosyayı işin çalıştığı yerde kullan: bir systemd <code>EnvironmentFile</code>, bir Docker
	<code>--env-file</code>, bir CI gizli değişkeni ya da bir kabukta:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Sunucu için komutları kopyala" />
</div>
<p>
	Yalnızca tek bir konuyu okuyan bir makine, örneğin uyarıları gösteren bir ekran, bunun yerine konunun gizli anahtarını
	alır: <code>whsp topics key backups --secret</code>. Anahtarları komut satırında değil, bir dosyada ya da değişkende
	tut; komut satırında kabuğunun geçmişinde kalırlar.
</p>

<h2 id="read">Okuma</h2>
<p>
	<code>whsp sub</code> saklananları yazdırır, sonra yeni iletileri bekler. Bir konu verirsen yalnızca onu, vermezsen sessize
	almadığın her konuyu gösterir; her satır hangi konudan olduğunu söyler.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Okuma komutunu kopyala" /></div>
<TableScroll label="whsp sub seçenekleri">
	<table>
		<thead>
			<tr><th scope="col">Seçenek</th><th scope="col">Ne yapar</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Saklananları yazdır, sonra dur</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Bu kadar iletiden sonra dur</td></tr>
			<tr><td><code>--json</code></td><td>Betikler için satır başına bir JSON nesnesi</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Her iletiyi gösterildikten sonra sunucudan sil; yalnızca bu makinenin okuduğu bir konu için</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Sunucu her iletiyi, teslim edilsin ya da edilmesin, süresi dolana kadar saklar; böylece çevrimdışı olan bir cihaz geri
	geldiğinde kaçırdıklarını alır.
</p>

<h2 id="webhooks">Yalnızca URL çağırabilen uygulamalar</h2>
<p>
	Home Assistant, Uptime Kuma, bir yönlendirici: ntfy ayarı ya da webhook’u olan her şey bir <strong>
		webhook konusuna
	</strong>
	gönderebilir. Sunucu böyle bir konunun her iletisini ulaştığı anda mühürler (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		iletilerin nasıl gizli kalır
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Webhook konusu komutlarını kopyala" />
</div>
<p>
	Konuyu bunun yerine uçtan uca mühürlü tutmak için uygulamanın yanında <code>whsp bridge</code> çalıştır: ntfy’ın
	biçimini kabul eder ve her iletiyi o makinede bir yayınlama anahtarıyla mühürler. Ayrıntılar ve bir Docker imajı
	<RepoLink path="docs/BRIDGE.md">kılavuzunda</RepoLink>.
</p>

<h2 id="more">Sunucular, günlükler ve güncellemeler</h2>
<ul>
	<li>
		<strong>Başka bir sunucu:</strong> <code>whsp login --server https://whsp.example.com</code> ya da
		<code>WHSP_SERVER</code>; aksini belirtmezsen whsp.dev.
	</li>
	<li>
		<strong>Bir komut neden başarısız oldu:</strong> <code>WHSP_LOG=debug</code> ne yaptığını, anahtar ya da belirteç göstermeden
		yazdırır.
	</li>
	<li>
		<strong>Çıkış kodları:</strong> <code>0</code> tamamlandı, <code>1</code> reddedildi ya da sunucuya ulaşılamadı,
		<code>2</code> komutta bir hata var.
	</li>
	<li>
		<strong>Güncelleme:</strong> kurduğun yolla (<code>brew upgrade whsp</code>, apt, dnf, AUR yardımcın). Bir sunucu
		daha yeni bir whsp gerektirdiğinde CLI bunu söyler ve gereken komutu verir.
	</li>
</ul>
