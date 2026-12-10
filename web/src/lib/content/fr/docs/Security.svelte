<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Un message est scellé sur la machine qui l’envoie et ouvert uniquement sur vos appareils. Le serveur entre les deux
	stocke et transmet quelque chose qu’il ne peut pas ouvrir, qu’il s’agisse de whsp.dev ou d’un serveur à vous.
</p>

<h2 id="sealed">Scellés là où ils sont envoyés</h2>
<p>
	Chaque sujet a sa propre paire de clés. <code>whsp pub</code> scelle un message avec la clé publique du sujet avant qu’il
	ne quitte la machine&nbsp;; seule la clé secrète du sujet l’ouvre, et cette clé se trouve dans votre coffre, sur vos appareils.
	Le serveur reçoit une enveloppe&nbsp;: le sujet auquel elle est destinée, son degré d’urgence, combien de temps la conserver,
	et des octets qu’il ne peut pas lire.
</p>

<h2 id="server">Ce que voit le serveur</h2>
<TableScroll label="Ce que le serveur voit et ne voit jamais">
	<table>
		<thead>
			<tr><th scope="col">Le serveur voit</th><th scope="col">Il ne voit jamais</th></tr>
		</thead>
		<tbody>
			<tr><td>Quels sujets sont les vôtres, sous forme d’identifiants</td><td>Les noms de vos sujets</td></tr>
			<tr>
				<td>Quand chaque message arrive, sa taille, sa priorité et sa durée de conservation</td>
				<td>Le contenu des messages d’un sujet scellé</td>
			</tr>
			<tr>
				<td>Votre e-mail, et quand chacun de vos appareils a été ajouté et actif pour la dernière fois</td>
				<td>Votre mot de passe, votre clé de récupération ou les noms de vos appareils</td>
			</tr>
			<tr>
				<td>Les adresses depuis lesquelles vos appareils se connectent</td>
				<td>Aucune clé capable d’ouvrir un message ou votre coffre</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	C’est voulu&nbsp;: la priorité reste à l’extérieur pour que les messages urgents passent en premier, et la durée de
	conservation pour que le serveur sache quand supprimer le message. Si ce que trahirait le rythme d’un sujet compte
	pour vous, répartissez-le sur deux sujets.
</p>

<h2 id="password">Votre mot de passe et vos clés</h2>
<p>
	Votre mot de passe ne quitte jamais votre appareil. Il y est transformé en clés&nbsp;: l’une prouve que c’est bien
	vous, l’autre déverrouille votre <strong>coffre</strong>, où sont conservés, chiffrés, les noms et les clés de vos
	sujets. Le serveur stocke le coffre sans pouvoir l’ouvrir&nbsp;; c’est ainsi qu’un nouvel appareil retrouve tous vos
	sujets quand vous vous connectez.
</p>
<p>
	La <strong>clé de récupération</strong> affichée à l’inscription ouvre le même coffre. Conservez-la&nbsp;: si vous oubliez
	votre mot de passe, elle vous permet de revenir sans rien perdre. Sans l’un ni l’autre, personne ne peut ouvrir votre coffre,
	nous compris.
</p>
<p>
	Connecter la CLI ne demande pas non plus de saisir votre mot de passe dans un terminal&nbsp;: <code>whsp login</code> affiche
	un lien, et l’application web où vous êtes connecté scelle la session pour cette seule machine une fois que vous l’approuvez.
</p>

<h2 id="machines">Des clés pour les machines</h2>
<p>
	Un serveur ou une tâche cron n’a pas besoin de votre compte. Donnez-lui la <strong>clé de publication</strong> d’un
	sujet (<code>whsp_pub_…</code>)&nbsp;: elle peut envoyer vers ce sujet et rien d’autre. Si elle fuit, quelqu’un peut
	envoyer vers ce sujet, mais ni le lire ni rien d’autre&nbsp;; supprimez le sujet, créez-en un nouveau et donnez sa clé
	à la machine.
</p>

<h2 id="webhooks">Sujets webhook</h2>
<p>
	Certaines applications ne savent qu’appeler une URL. Pour elles, vous pouvez faire d’un sujet un <strong>
		sujet webhook
	</strong>, un choix fait à son ajout et qui vaut pour toute sa durée de vie. Ses messages arrivent au serveur tels
	qu’ils ont été envoyés, et le serveur scelle chacun d’eux dès son arrivée et n’en garde que la copie scellée. Le
	serveur voit donc le contenu de ces messages à leur entrée, mais jamais celui des messages d’un sujet scellé.
	Quiconque a l’URL peut envoyer vers le sujet&nbsp;: une nouvelle URL désactive immédiatement l’ancienne. Pour garder
	une telle application scellée de bout en bout, lancez <code>whsp bridge</code> à côté d’elle (<a
		class="link-quiet"
		href={siteHref('/docs/cli')}
	>
		Utiliser la CLI
	</a>).
</p>

<h2 id="notifications">Notifications</h2>
<p>
	Pour joindre un téléphone ou un navigateur dont l’application est fermée, le serveur demande à Apple, à Google ou à
	l’éditeur du navigateur de le réveiller. Ils apprennent que quelque chose est arrivé et quand, jamais quoi&nbsp;: le
	message reste scellé jusqu’à ce que votre appareil l’ouvre. Les notifications dans un navigateur restent désactivées
	tant que vous ne les activez pas.
</p>

<h2 id="check">Vérifiez par vous-même</h2>
<p>
	Le code source de whsp est public. Le <RepoLink path="docs/ARCHITECTURE.md#security-model">
		modèle de sécurité
	</RepoLink>
	détaille tout ce qui précède, et le <RepoLink path="docs/PROTOCOL.md">protocole</RepoLink> le chiffrement, avec des vecteurs
	de test que chaque client passe.
</p>
