<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Bir ileti, onu gönderen makinede mühürlenir ve yalnızca senin cihazlarında açılır. Aradaki sunucu, ister whsp.dev
	ister kendi sunucun olsun, açamadığı bir şeyi saklar ve iletir.
</p>

<h2 id="sealed">Gönderildikleri yerde mühürlenir</h2>
<p>
	Her konunun kendine ait bir anahtar çifti vardır. <code>whsp pub</code> bir iletiyi, makineden çıkmadan önce konunun açık
	anahtarıyla mühürler; onu yalnızca konunun gizli anahtarı açar ve o anahtar kasanda, senin cihazlarındadır. Sunucu bir zarf
	alır: hangi konu için olduğu, ne kadar acil olduğu, ne kadar saklanacağı ve okuyamadığı baytlar.
</p>

<h2 id="server">Sunucu neyi görür</h2>
<TableScroll label="Sunucunun gördükleri ve asla görmedikleri">
	<table>
		<thead>
			<tr><th scope="col">Sunucunun gördükleri</th><th scope="col">Asla görmedikleri</th></tr>
		</thead>
		<tbody>
			<tr><td>Hangi konuların senin olduğu, kimlik olarak</td><td>Konularının adları</td></tr>
			<tr>
				<td>Her iletinin ne zaman geldiği, boyutu, önceliği ve ne kadar saklanacağı</td>
				<td>Mühürlü bir konunun iletilerinde ne yazdığı</td>
			</tr>
			<tr>
				<td>E-postan ve her cihazının ne zaman eklendiği ve en son ne zaman etkin olduğu</td>
				<td>Parolan, kurtarma anahtarın ya da cihazlarının adları</td>
			</tr>
			<tr><td>Cihazlarının bağlandığı adresler</td><td>Bir iletiyi ya da kasanı açan herhangi bir anahtar</td></tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Bu bilinçli bir tasarım: öncelik dışarıda kalır ki acil iletiler önce gitsin; saklama süresi de dışarıda kalır ki
	sunucu iletiyi ne zaman sileceğini bilsin. Bir konunun zamanlamasının ele verebilecekleri senin için önemliyse, onu
	iki konuya böl.
</p>

<h2 id="password">Parolan ve anahtarların</h2>
<p>
	Parolan cihazından hiç çıkmaz. Orada anahtarlara dönüştürülür: biri senin olduğunu kanıtlar, diğeri
	<strong>kasanın</strong> kilidini açar; konularının adları ve anahtarları orada şifreli olarak tutulur. Sunucu kasayı saklar
	ama açamaz; oturum açtığında yeni bir cihaz her konuyu bu sayede alır.
</p>
<p>
	Kaydolurken sana gösterilen <strong>kurtarma anahtarı</strong> aynı kasayı açar. Onu sakla: parolanı unutursan hiçbir şey
	kaybetmeden yeniden girmeni sağlar. İkisi de olmadan, biz dahil hiç kimse kasanı açamaz.
</p>
<p>
	CLI’da oturum açarken de parolanı terminale yazmazsın: <code>whsp login</code> bir bağlantı gösterir ve oturum açtığın web
	uygulaması, sen onayladığında oturumu yalnızca o makineye mühürler.
</p>

<h2 id="machines">Makineler için anahtarlar</h2>
<p>
	Bir sunucunun ya da cron işinin hesabına ihtiyacı yoktur. Ona bir konunun <strong>yayınlama anahtarını</strong> ver (<code>
		whsp_pub_…
	</code>): o konuya gönderebilir, başka hiçbir şey yapamaz. Anahtar sızarsa biri o konuya gönderebilir ama konuyu ya da
	başka bir şeyi okuyamaz; konuyu sil, yenisini oluştur ve makineye yeni konunun anahtarını ver.
</p>

<h2 id="webhooks">Webhook konuları</h2>
<p>
	Bazı uygulamalar yalnızca bir URL çağırabilir. Onlar için bir konuyu <strong>webhook konusu</strong> yapabilirsin; bu
	seçimi konuyu eklerken yaparsın ve konu var olduğu sürece geçerli kalır. İletileri sunucuya gönderildikleri haliyle
	ulaşır; sunucu her birini geldiği anda mühürler ve yalnızca mühürlü kopyayı tutar. Yani sunucu bu iletilerde ne
	yazdığını gelirken görür; mühürlü bir konunun iletilerininkini ise asla. URL’yi bilen herkes konuya gönderebilir: yeni
	bir URL eskisini hemen geçersiz kılar. Böyle bir uygulamayı uçtan uca mühürlü tutmak için yanında
	<code>whsp bridge</code> çalıştır (<a class="link-quiet" href={siteHref('/docs/cli')}> CLI’ı kullanmak </a>).
</p>

<h2 id="notifications">Bildirimler</h2>
<p>
	Uygulaması kapalıyken bir telefona ya da tarayıcıya ulaşmak için sunucu Apple’dan, Google’dan ya da tarayıcının
	yapımcısından onu uyandırmasını ister. Onlar bir şeyin geldiğini ve ne zaman geldiğini öğrenir, ne olduğunu asla:
	içindeki ileti, cihazın onu açana kadar mühürlü kalır. Tarayıcıdaki bildirimler sen açana kadar kapalıdır.
</p>

<h2 id="check">Kendin kontrol et</h2>
<p>
	whsp’nin kaynak kodu yayımlanmıştır. <RepoLink path="docs/ARCHITECTURE.md#security-model">Güvenlik modeli</RepoLink>
	yukarıdakilerin tüm ayrıntılarını, <RepoLink path="docs/PROTOCOL.md">protokol</RepoLink> ise şifrelemeyi, her istemcinin
	geçtiği test vektörleriyle birlikte içerir.
</p>
