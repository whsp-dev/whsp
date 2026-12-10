<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import CodeBlock from '$lib/components/site/CodeBlock.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// Running a server of your own. Every fact here comes from README.md (Self-hosting on Linux), deploy/ and docs/PROTOCOL.md
	// (§6, Running whsp-server): change this page with them.
	const install =
		"deploy/push.sh you@host arm64\nssh -t you@host 'sudoedit /etc/whsp.env && sudo systemctl start whsp'";
	const backup = `sqlite3 /var/lib/whsp/whsp.db "VACUUM INTO '/backup/whsp.db'"`;
</script>

<p>
	Çoğu kişinin buna ihtiyacı yok: whsp.dev ücretsiz ve mühürlü bir konunun iletilerini, senin kuracağın bir sunucu gibi,
	o da okuyamaz (<a class="link-quiet" href={siteHref('/docs/security')}>iletilerin nasıl gizli kalır</a>). Kendi
	sunucunu çalıştırmayı seviyorsan, bu whsp.dev’in çalıştırdığı sunucunun aynısı; kendi sınırlarınla, kişisel ve diğer
	ticari olmayan kullanımlar için.
</p>

<h2 id="need">Neye ihtiyacın var</h2>
<ul>
	<li>
		glibc ve SQLite 3.40 ya da daha yenisi olan, x64 ya da arm64 bir Linux makinesi: denendiği sistemler Debian 13 ve
		Raspberry Pi OS
	</li>
	<li>Sunucunun önünde HTTPS olan bir alan adı: aynı makinede bir ters vekil sunucu ya da bir tünel</li>
	<li>Şimdilik derlemek için bir Mac: henüz indirilebilecek hazır bir sunucu yok</li>
</ul>

<h2 id="install">Kurulum</h2>
<p>
	Mac’indeki <RepoLink>kaynak kodun</RepoLink> bir kopyasından bu komutlar sunucuyu ve web uygulamasını derler, onları bir
	systemd hizmeti olarak kurar ve makinede <code>sudo</code> ister:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Kurulum komutlarını kopyala" />
</div>
<p>
	İlk kurulum sunucuyu başlatmaz: önce <code>/etc/whsp.env</code> dosyasını doldur; onu
	<RepoLink path="deploy/whsp.env.example">örnekten</RepoLink> oluştur. Sunucu kendi kullanıcısıyla çalışır, veritabanını
	<code>/var/lib/whsp</code> içinde tutar ve vekil sunucun için <code>127.0.0.1</code> üzerinde dinler.
	<code>push.sh</code>’ı yeniden çalıştırmak onu günceller; ayarların ve verilerin korunur.
</p>

<h2 id="settings">Ayarlar</h2>
<TableScroll label="Ana ayarlar">
	<table>
		<thead>
			<tr><th scope="col">Ayar</th><th scope="col">Ne yapar</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td>Kendi hesabın oluşturulduktan sonra <code>false</code>, böylece başka kimse kaydolamaz</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td><td>Bir hesabın en fazla konu sayısı: ayarlanmazsa <code>100</code></td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>Bir hesabın konularının günde alabileceği en fazla ileti: ayarlanmazsa sınır yok</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td><td>Bir iletinin en uzun saklanma süresi: ayarlanmazsa <code>7d</code></td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>Vekil sunucunun adresi (<code>127.0.0.1</code>); böylece her istemci kendi hız sınırlarını alır</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Tüm ayarlar <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">protokolde</RepoLink>.</p>

<h2 id="use">Kullanım</h2>
<p>
	Alan adının <code>/app</code> adresindeki web uygulamasında kaydol, sonra CLI’ı ona yönlendir:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Oturum açma komutunu kopyala" />
</div>
<p>
	Telefon uygulamaları şimdilik whsp.dev’i kullanıyor: içlerinde kendi sunucunu seçebilmen yakında geliyor. Tarayıcılar
	senin sunucundan da whsp.dev’den olduğu gibi bildirim alır.
</p>

<h2 id="backups">Yedekleme</h2>
<p>
	<code>/etc/whsp.env</code> dosyasını ve veritabanının çalışırken alınmış bir kopyasını sakla, asla canlı dosyayı
	değil.
	<code>whsp</code> kullanıcısı olarak:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Yedekleme komutunu kopyala" />
</div>
