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
	Envoyez depuis vos scripts, cron et la CI, et lisez dans un terminal. La CLI fonctionne sous macOS (Apple silicon) et
	Linux (x64 et arm64)&nbsp;; sous Windows, utilisez l’application web ou lancez la CLI Linux dans WSL.
</p>

<h2 id="install">Installation</h2>
<h3>macOS, ou Linux avec Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Copier la commande Homebrew" /></div>
<h3>Debian et Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Copier les commandes apt" /></div>
<h3>Fedora, RHEL, Rocky Linux et AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Copier les commandes dnf" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Copier la commande AUR" /></div>
<h3>Tout le reste&nbsp;: l’archive de la version</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Copier les commandes de l’archive Linux" /></div>
<p>Sur un Mac sans Homebrew&nbsp;:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Copier les commandes de l’archive macOS" /></div>

<h2 id="sign-in">Se connecter</h2>
<p>
	<code>whsp login</code> affiche un lien et tente de l’ouvrir. Ouvrez-le là où vous êtes connecté à l’application web,
	vérifiez que le code correspond et approuvez&nbsp;: aucun mot de passe n’est saisi dans le terminal.
	<code>whsp whoami</code> indique à quel compte et à quel serveur cette machine est connectée, et
	<code>whsp logout</code> la déconnecte.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Copier la commande de connexion" /></div>

<h2 id="topics">Sujets</h2>
<p>
	Un sujet, c’est là où vont les messages&nbsp;: un pour les sauvegardes, un pour la porte d’entrée. Les sujets sont
	dans votre coffre, donc chaque appareil sur lequel vous vous connectez les retrouve.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Copier les commandes des sujets" />
</div>
<p>
	Mettre un sujet en sourdine le retire de <code>whsp sub</code> sans sujet, de «&nbsp;Tous sauf sourdine&nbsp;» dans la boîte
	de réception et des notifications, sur tous vos appareils&nbsp;; ses messages arrivent quand même. Supprimer un sujet efface
	ses messages du serveur et rend ses clés inutilisables.
</p>

<h2 id="send">Envoyer</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Copier les commandes d’envoi" />
</div>
<p>Sans message, <code>pub</code> le lit sur son entrée.</p>
<TableScroll label="Options de whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Option</th><th scope="col">Effet</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Un titre au-dessus du texte</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					De <code>1</code> à <code>5</code>, ou <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Étiquettes&nbsp;: répétez l’option ou séparez-les par des virgules</td></tr>
			<tr><td><code>--click</code></td><td>Un lien que la notification ouvre</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Un bouton qui ouvre un lien, jusqu’à trois</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Combien de temps le serveur le conserve&nbsp;: de <code>1h</code> à <code>7d</code>, <code>3d</code> par
					défaut. Un serveur ne conserve rien plus longtemps qu’il ne l’autorise, et <code>pub</code> indique quand le message
					expire.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">Depuis un serveur, cron ou la CI</h2>
<p>
	Une machine qui ne fait qu’envoyer n’a pas besoin de votre compte&nbsp;: donnez-lui la <strong>
		clé de publication
	</strong> du sujet, qui peut envoyer vers ce sujet mais pas le lire. Sur votre machine&nbsp;:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Copier la commande de la clé de publication" />
</div>
<p>
	Utilisez ensuite le fichier là où la tâche s’exécute&nbsp;: un <code>EnvironmentFile</code> systemd, un
	<code>--env-file</code> Docker, un secret de CI, ou dans un shell&nbsp;:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Copier les commandes pour le serveur" />
</div>
<p>
	Une machine qui ne fait que lire un sujet, comme un écran qui affiche des alertes, reçoit plutôt sa clé secrète&nbsp;:
	<code>whsp topics key backups --secret</code>. Gardez les clés dans un fichier ou une variable plutôt que sur la ligne
	de commande, où elles resteraient dans l’historique de votre shell.
</p>

<h2 id="read">Lire</h2>
<p>
	<code>whsp sub</code> affiche ce qui est stocké, puis attend les nouveaux messages. Avec un sujet, celui-là seulement&nbsp;;
	sans sujet, tous ceux que vous n’avez pas mis en sourdine, chaque ligne indiquant lequel.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Copier la commande de lecture" /></div>
<TableScroll label="Options de whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Option</th><th scope="col">Effet</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Afficher ce qui est stocké, puis s’arrêter</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>S’arrêter après ce nombre de messages</td></tr>
			<tr><td><code>--json</code></td><td>Un objet JSON par ligne, pour les scripts</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Supprimer chaque message du serveur une fois affiché, pour un sujet que seule cette machine lit</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Le serveur conserve chaque message jusqu’à son expiration, qu’il ait été distribué ou non&nbsp;: un appareil resté
	hors ligne rattrape son retard à son retour.
</p>

<h2 id="webhooks">Les applications qui ne savent qu’appeler une URL</h2>
<p>
	Home Assistant, Uptime Kuma, un routeur&nbsp;: tout ce qui a un réglage ntfy ou un webhook peut publier vers un <strong>
		sujet webhook
	</strong>. Le serveur scelle chacun de ses messages dès son arrivée (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		comment vos messages restent privés
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Copier les commandes du sujet webhook" />
</div>
<p>
	Pour garder plutôt le sujet scellé de bout en bout, lancez <code>whsp bridge</code> à côté de l’application&nbsp;: il
	accepte le format de ntfy et scelle chaque message sur cette machine avec une clé de publication. Son <RepoLink
		path="docs/BRIDGE.md"
	>
		guide
	</RepoLink> donne les détails et une image Docker.
</p>

<h2 id="more">Serveurs, journaux et mises à jour</h2>
<ul>
	<li>
		<strong>Un autre serveur&nbsp;:</strong> <code>whsp login --server https://whsp.example.com</code>, ou
		<code>WHSP_SERVER</code>&nbsp;; whsp.dev par défaut.
	</li>
	<li>
		<strong>Pourquoi une commande a échoué&nbsp;:</strong> <code>WHSP_LOG=debug</code> affiche ce qu’elle a fait, sans clés
		ni jetons.
	</li>
	<li>
		<strong>Codes de sortie&nbsp;:</strong> <code>0</code> terminé, <code>1</code> refusé ou serveur injoignable,
		<code>2</code> une erreur dans la commande.
	</li>
	<li>
		<strong>Mise à jour&nbsp;:</strong> de la manière dont vous l’avez installée (<code>brew upgrade whsp</code>, apt,
		dnf, votre assistant AUR). Quand un serveur exige un whsp plus récent, la CLI le signale et donne la commande.
	</li>
</ul>
