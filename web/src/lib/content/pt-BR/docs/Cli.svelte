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
	Envie de scripts, cron e CI, e leia no terminal. A CLI roda no macOS (Apple silicon) e no Linux (x64 e arm64); no
	Windows, use o aplicativo web ou rode a CLI do Linux no WSL.
</p>

<h2 id="install">Instalação</h2>
<h3>macOS, ou Linux com Homebrew</h3>
<div class="mt-3"><CodeBlock code={BREW_INSTALL} label="Copiar o comando do Homebrew" /></div>
<h3>Debian e Ubuntu</h3>
<div class="mt-3"><CodeBlock code={APT_INSTALL} label="Copiar os comandos do apt" /></div>
<h3>Fedora, RHEL, Rocky Linux e AlmaLinux</h3>
<div class="mt-3"><CodeBlock code={DNF_INSTALL} label="Copiar os comandos do dnf" /></div>
<h3>Arch Linux</h3>
<div class="mt-3"><CodeBlock code={`yay -S ${AUR_BINARY}`} label="Copiar o comando do AUR" /></div>
<h3>Qualquer outro: o arquivo da versão</h3>
<div class="mt-3"><CodeBlock code={LINUX_ARCHIVE_INSTALL} label="Copiar os comandos do arquivo para Linux" /></div>
<p>Em um Mac sem Homebrew:</p>
<div class="mt-3"><CodeBlock code={MAC_ARCHIVE_INSTALL} label="Copiar os comandos do arquivo para macOS" /></div>

<h2 id="sign-in">Entrar</h2>
<p>
	<code>whsp login</code> mostra um link e tenta abri-lo. Abra-o onde você já entrou no aplicativo web, confira se o
	código é o mesmo e aprove: nenhuma senha é digitada no terminal. <code>whsp whoami</code> diz em qual conta e em qual
	servidor esta máquina entrou, e <code>whsp logout</code> encerra a sessão dela.
</p>
<div class="mt-3"><CodeBlock code="whsp login" label="Copiar comando de acesso" /></div>

<h2 id="topics">Tópicos</h2>
<p>
	Um tópico é para onde as mensagens vão: um para os backups, outro para a porta da frente. Os tópicos ficam no seu
	cofre, então todo dispositivo em que você entra tem todos eles.
</p>
<div class="mt-3">
	<CodeBlock code={topicCommands} label="Copiar os comandos de tópicos" />
</div>
<p>
	Silenciar tira um tópico do <code>whsp sub</code> sem tópico, de “Todos os não silenciados” na caixa de entrada e das notificações,
	em todos os dispositivos; as mensagens dele continuam chegando. Remover um tópico apaga as mensagens dele do servidor e
	faz as chaves dele pararem de funcionar.
</p>

<h2 id="send">Enviar</h2>
<div class="mt-3">
	<CodeBlock code={sendCommands} label="Copiar os comandos de envio" />
</div>
<p>Sem mensagem, o <code>pub</code> a lê da entrada padrão.</p>
<TableScroll label="Opções do whsp pub">
	<table>
		<thead>
			<tr><th scope="col">Opção</th><th scope="col">O que faz</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--title</code></td><td>Um título acima do texto</td></tr>
			<tr>
				<td><code>--priority</code></td>
				<td>
					De <code>1</code> a <code>5</code>, ou <code>min</code>, <code>low</code>, <code>default</code>,
					<code>high</code>, <code>max</code>
				</td>
			</tr>
			<tr><td><code>--tag</code></td><td>Etiquetas: repita a opção ou separe-as com vírgulas</td></tr>
			<tr><td><code>--click</code></td><td>Um link que a notificação abre</td></tr>
			<tr><td><code>--action "Label=URL"</code></td><td>Um botão que abre um link, até três</td></tr>
			<tr>
				<td><code>--ttl</code></td>
				<td>
					Por quanto tempo o servidor a mantém: de <code>1h</code> a <code>7d</code>, <code>3d</code> se você não disser
					nada. Um servidor não mantém nada por mais tempo do que permite, e o <code>pub</code> avisa quando ela expira.
				</td>
			</tr>
		</tbody>
	</table>
</TableScroll>

<h2 id="servers">De um servidor, cron ou CI</h2>
<p>
	Uma máquina que só envia não precisa da sua conta: dê a ela a <strong>chave de publicação</strong> do tópico, que pode enviar
	para esse tópico e não pode lê-lo. Na sua máquina:
</p>
<div class="mt-3">
	<CodeBlock code="whsp topics key backups > backups.env" label="Copiar o comando da chave de publicação" />
</div>
<p>
	Depois use o arquivo onde o job roda: um <code>EnvironmentFile</code> do systemd, um <code>--env-file</code> do Docker,
	um secret de CI ou, em um shell:
</p>
<div class="mt-3">
	<CodeBlock code={serverCommands} label="Copiar os comandos para o servidor" />
</div>
<p>
	Uma máquina que só lê um tópico, como uma tela que mostra alertas, recebe em vez disso a chave secreta dele:
	<code>whsp topics key backups --secret</code>. Guarde as chaves em um arquivo ou em uma variável, e não na linha de
	comando, onde ficariam no histórico do seu shell.
</p>

<h2 id="read">Ler</h2>
<p>
	<code>whsp sub</code> mostra o que está armazenado e depois espera novas mensagens. Com um tópico, só ele; sem nenhum, todos
	os tópicos que você não silenciou, cada linha dizendo de qual é.
</p>
<div class="mt-3"><CodeBlock code="whsp sub backups" label="Copiar o comando de leitura" /></div>
<TableScroll label="Opções do whsp sub">
	<table>
		<thead>
			<tr><th scope="col">Opção</th><th scope="col">O que faz</th></tr>
		</thead>
		<tbody>
			<tr><td><code>--once</code></td><td>Mostrar o que está armazenado e parar</td></tr>
			<tr><td><code>--limit &lt;n&gt;</code></td><td>Parar depois desse número de mensagens</td></tr>
			<tr><td><code>--json</code></td><td>Um objeto JSON por linha, para scripts</td></tr>
			<tr>
				<td><code>--delete</code></td>
				<td>Apagar cada mensagem do servidor depois de mostrada, para um tópico que só esta máquina lê</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	O servidor mantém cada mensagem até o tempo dela acabar, entregue ou não, então um dispositivo que estava offline se
	atualiza quando volta.
</p>

<h2 id="webhooks">Apps que só conseguem chamar uma URL</h2>
<p>
	Home Assistant, Uptime Kuma, um roteador: qualquer coisa com uma configuração de ntfy ou um webhook pode publicar em
	um <strong> tópico de webhook </strong>. O servidor sela cada mensagem dele assim que ela chega (<a
		class="link-quiet"
		href={siteHref('/docs/security')}
	>
		como suas mensagens continuam privadas
	</a>).
</p>
<div class="mt-3">
	<CodeBlock code={webhookCommands} label="Copiar os comandos do tópico de webhook" />
</div>
<p>
	Para manter o tópico selado de ponta a ponta, rode o <code>whsp bridge</code> ao lado do app: ele aceita o formato do
	ntfy e sela cada mensagem nessa máquina com uma chave de publicação. O <RepoLink path="docs/BRIDGE.md">guia</RepoLink> dele
	tem os detalhes e uma imagem Docker.
</p>

<h2 id="more">Servidores, logs e atualizações</h2>
<ul>
	<li>
		<strong>Outro servidor:</strong> <code>whsp login --server https://whsp.example.com</code>, ou
		<code>WHSP_SERVER</code>; whsp.dev se você não disser nada.
	</li>
	<li>
		<strong>Por que um comando falhou:</strong> <code>WHSP_LOG=debug</code> mostra o que ele fez, sem chaves nem tokens.
	</li>
	<li>
		<strong>Códigos de saída:</strong> <code>0</code> concluído, <code>1</code> recusado ou o servidor não pôde ser
		alcançado, <code>2</code> um erro no comando.
	</li>
	<li>
		<strong>Atualizar:</strong> do mesmo jeito que você instalou (<code>brew upgrade whsp</code>, apt, dnf, seu helper
		do AUR). Quando um servidor precisa de um whsp mais novo, a CLI avisa e mostra o comando.
	</li>
</ul>
