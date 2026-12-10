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
	A maioria das pessoas não precisa: o whsp.dev é gratuito e não consegue ler as mensagens de um tópico selado, assim
	como um servidor seu também não conseguiria (<a class="link-quiet" href={siteHref('/docs/security')}>
		como suas mensagens continuam privadas
	</a>). Se você gosta de rodar o seu, é o mesmo servidor que roda o whsp.dev, com seus próprios limites, para uso
	pessoal e outros usos não comerciais.
</p>

<h2 id="need">Do que você precisa</h2>
<ul>
	<li>
		Uma máquina Linux com glibc e SQLite 3.40 ou mais recente, x64 ou arm64: ele é testado no Debian 13 e no Raspberry
		Pi OS
	</li>
	<li>Um domínio com HTTPS na frente do servidor: um proxy reverso ou um túnel na mesma máquina</li>
	<li>Um Mac para compilar, por enquanto: ainda não há um servidor pronto para baixar</li>
</ul>

<h2 id="install">Instalação</h2>
<p>
	A partir de uma cópia do <RepoLink>código-fonte</RepoLink> no seu Mac, isto compila o servidor e o aplicativo web, instala
	os dois como um serviço do systemd e pede <code>sudo</code> na máquina:
</p>
<div class="mt-3">
	<CodeBlock code={install} label="Copiar os comandos de instalação" />
</div>
<p>
	A primeira instalação não o inicia: preencha antes o <code>/etc/whsp.env</code>, feito a partir
	<RepoLink path="deploy/whsp.env.example">do exemplo</RepoLink>. Ele roda com um usuário próprio, guarda o banco de
	dados em <code>/var/lib/whsp</code> e escuta em <code>127.0.0.1</code> para o seu proxy. Rodar <code>push.sh</code> de novo
	o atualiza e mantém suas configurações e seus dados.
</p>

<h2 id="settings">Configurações</h2>
<TableScroll label="As principais configurações">
	<table>
		<thead>
			<tr><th scope="col">Configuração</th><th scope="col">O que faz</th></tr>
		</thead>
		<tbody>
			<tr>
				<td><code>WHSP_ALLOW_SIGNUP</code></td>
				<td><code>false</code> depois que sua própria conta existir, para ninguém mais se cadastrar</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TOPICS</code></td><td>
					O máximo de tópicos por conta: <code>100</code> se não for definido
				</td>
			</tr>
			<tr>
				<td><code>WHSP_DAILY_MESSAGES</code></td>
				<td>O máximo de mensagens por dia que os tópicos de uma conta aceitam: sem limite se não for definido</td>
			</tr>
			<tr>
				<td><code>WHSP_MAX_TTL</code></td><td>
					O tempo máximo que uma mensagem é mantida: <code>7d</code> se não for definido
				</td>
			</tr>
			<tr>
				<td><code>WHSP_TRUSTED_PROXIES</code></td>
				<td>
					O endereço do seu proxy (<code>127.0.0.1</code>), para que cada cliente tenha seus próprios limites de taxa
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>Todas as configurações estão <RepoLink path="docs/PROTOCOL.md#6-running-whsp-server">no protocolo</RepoLink>.</p>

<h2 id="use">Usar</h2>
<p>
	Cadastre-se no aplicativo web dele, em <code>/app</code> no seu domínio, e depois aponte a CLI para ele:
</p>
<div class="mt-3">
	<CodeBlock code="whsp login --server https://whsp.example.com" label="Copiar comando de acesso" />
</div>
<p>
	Os apps para celular usam o whsp.dev por enquanto: a escolha do seu próprio servidor neles está a caminho. Os
	navegadores recebem notificações do seu servidor do mesmo jeito que do whsp.dev.
</p>

<h2 id="backups">Backup</h2>
<p>
	Guarde o <code>/etc/whsp.env</code> e uma cópia do banco de dados feita com ele rodando, nunca o arquivo em uso. Como
	o usuário <code>whsp</code>:
</p>
<div class="mt-3">
	<CodeBlock code={backup} label="Copiar o comando de backup" />
</div>
