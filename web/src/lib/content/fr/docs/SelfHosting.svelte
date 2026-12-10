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
	La plupart des gens n’en ont pas besoin&nbsp;: whsp.dev est gratuit, et il ne peut pas plus lire les messages d’un
	sujet scellé qu’un serveur à vous (<a class="link-quiet" href={siteHref('/docs/security')}>
		comment vos messages restent privés
	</a>). Si vous aimez gérer le vôtre, c’est le même serveur que celui de whsp.dev, avec vos propres limites, pour un
	usage personnel ou tout autre usage non commercial.
</p>

<h2 id="need">Ce qu’il vous faut</h2>
<ul>
	<li>
		Une machine Linux avec glibc et SQLite 3.40 ou plus récent, x64 ou arm64&nbsp;: il est testé sous Debian 13 et
		Raspberry Pi OS
	</li>
	<li>Un domaine avec HTTPS devant le serveur&nbsp;: un proxy inverse ou un tunnel sur la même machine</li>
	<li>Un Mac pour le compiler, pour l’instant&nbsp;: il n’y a pas encore de serveur prêt à télécharger</li>
</ul>

<h2 id="install">Installation</h2>
<p>
	Depuis une copie du <RepoLink>code source</RepoLink> sur votre Mac, ceci compile le serveur et l’application web, les installe
	comme service systemd et demande <code>sudo</code> sur la machine&nbsp;:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Copier les commandes d’installation" />
</div>
<p>
	La première installation ne le démarre pas&nbsp;: remplissez d’abord <code>/etc/whsp.env</code>, créé à partir de
	<RepoLink path="deploy/whsp.env.example">l’exemple</RepoLink>. Il tourne sous son propre utilisateur, garde sa base de
	données dans <code>/var/lib/whsp</code> et écoute sur <code>127.0.0.1</code> pour votre proxy. Relancer
	<code>push.sh</code> le met à jour en conservant vos réglages et vos données.
</p>

<h2 id="settings">Réglages</h2>
<TableScroll label="Les principaux réglages">
	<table>
		<thead>
			<tr><th scope="col">Réglage</th><th scope="col">Effet</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code> une fois votre propre compte créé, pour que personne d’autre ne s’inscrive</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td><td>
					Le nombre maximal de sujets par compte&nbsp;: <code>100</code> par défaut
				</td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>
					Le nombre maximal de messages que les sujets d’un compte acceptent par jour&nbsp;: aucune limite par défaut
				</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td><td>
					La durée maximale de conservation d’un message&nbsp;: <code>7d</code> par défaut
				</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>
					L’adresse de votre proxy (<code>127.0.0.1</code>), pour que chaque client ait ses propres limites de débit
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Tous les réglages sont décrits dans <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">le protocole</RepoLink>.
</p>

<h2 id="use">L’utiliser</h2>
<p>
	Inscrivez-vous dans son application web, à l’adresse <code>/app</code> de votre domaine, puis faites pointer la CLI dessus&nbsp;:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Copier la commande de connexion" />
</div>
<p>
	Les applications mobiles utilisent whsp.dev pour l’instant&nbsp;: le choix de votre propre serveur y est prévu. Les
	navigateurs reçoivent les notifications de votre serveur comme celles de whsp.dev.
</p>

<h2 id="backups">Sauvegarder</h2>
<p>
	Conservez <code>/etc/whsp.env</code> et une copie de la base de données faite pendant qu’il tourne, jamais le fichier
	en cours d’utilisation. En tant qu’utilisateur <code>whsp</code>&nbsp;:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Copier la commande de sauvegarde" />
</div>
