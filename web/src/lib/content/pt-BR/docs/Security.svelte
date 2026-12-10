<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	Uma mensagem é selada na máquina que a envia e aberta só nos seus dispositivos. O servidor no meio do caminho armazena
	e repassa algo que não consegue abrir, seja o whsp.dev ou um servidor seu.
</p>

<h2 id="sealed">Seladas onde são enviadas</h2>
<p>
	Cada tópico tem seu próprio par de chaves. <code>whsp pub</code> sela uma mensagem com a chave pública do tópico antes que
	ela saia da máquina; só a chave secreta do tópico a abre, e essa chave fica no seu cofre, nos seus dispositivos. O servidor
	recebe um envelope: para qual tópico ele é, qual a urgência, por quanto tempo mantê-lo e bytes que ele não consegue ler.
</p>

<h2 id="server">O que o servidor vê</h2>
<TableScroll label="O que o servidor vê e o que nunca vê">
	<table>
		<thead>
			<tr><th scope="col">O servidor vê</th><th scope="col">Ele nunca vê</th></tr>
		</thead>
		<tbody>
			<tr><td>Quais tópicos são seus, como IDs</td><td>Os nomes dos seus tópicos</td></tr>
			<tr>
				<td>Quando cada mensagem chega, o tamanho, a prioridade e por quanto tempo mantê-la</td>
				<td>O que dizem as mensagens de um tópico selado</td>
			</tr>
			<tr>
				<td>Seu e-mail, e quando cada um dos seus dispositivos foi adicionado e esteve ativo pela última vez</td>
				<td>Sua senha, sua chave de recuperação ou os nomes dos seus dispositivos</td>
			</tr>
			<tr>
				<td>Os endereços de onde seus dispositivos se conectam</td>
				<td>Nenhuma chave que abra uma mensagem ou o seu cofre</td>
			</tr>
		</tbody>
	</table>
</TableScroll>
<p>
	Isso é proposital: a prioridade fica do lado de fora para que mensagens urgentes passem na frente, e o tempo de
	retenção para que o servidor saiba quando apagar a mensagem. Se o que o ritmo de um tópico revelaria importa para
	você, divida-o em dois tópicos.
</p>

<h2 id="password">Sua senha e suas chaves</h2>
<p>
	Sua senha nunca sai do seu dispositivo. Ali ela vira chaves: uma prova que é você, a outra desbloqueia o seu
	<strong>cofre</strong>, onde os nomes e as chaves dos seus tópicos ficam guardados, criptografados. O servidor
	armazena o cofre e não consegue abri-lo; é assim que um dispositivo novo recebe todos os tópicos quando você entra.
</p>
<p>
	A <strong>chave de recuperação</strong> exibida no cadastro abre o mesmo cofre. Guarde-a: se você esquecer sua senha, ela
	traz você de volta sem perder nada. Sem nenhuma das duas, ninguém consegue abrir o seu cofre, nem nós.
</p>
<p>
	Entrar na CLI também não exige digitar sua senha em um terminal: <code>whsp login</code> mostra um link, e o aplicativo
	web em que você já entrou sela a sessão para aquela única máquina assim que você aprova.
</p>

<h2 id="machines">Chaves para máquinas</h2>
<p>
	Um servidor ou um job do cron não precisa da sua conta. Dê a ele a <strong>chave de publicação</strong> de um tópico (<code>
		whsp_pub_…
	</code>): ela pode enviar para esse tópico e nada mais. Se ela vazar, alguém pode enviar para esse tópico, mas não
	pode lê-lo nem fazer mais nada; exclua o tópico, crie um novo e dê a chave dele para a máquina.
</p>

<h2 id="webhooks">Tópicos webhook</h2>
<p>
	Alguns apps só conseguem chamar uma URL. Para eles, você pode tornar um tópico um <strong>tópico de webhook</strong>,
	uma escolha feita ao adicioná-lo e que vale por toda a vida dele. As mensagens dele chegam ao servidor como foram
	enviadas, e o servidor sela cada uma no momento em que chega e guarda só a cópia selada. Ou seja, o servidor vê o que
	essas mensagens dizem, na chegada, e nunca o que dizem as de um tópico selado. Quem tem a URL pode enviar para o
	tópico: uma URL nova desativa a antiga na hora. Para manter um app desses selado de ponta a ponta, rode o
	<code>whsp bridge</code>
	ao lado dele (<a class="link-quiet" href={siteHref('/docs/cli')}> Usar a CLI </a>).
</p>

<h2 id="notifications">Notificações</h2>
<p>
	Para alcançar um celular ou um navegador enquanto o app está fechado, o servidor pede à Apple, ao Google ou ao
	fabricante do navegador que o acorde. Eles ficam sabendo que algo chegou e quando, nunca o quê: a mensagem continua
	selada até o seu dispositivo abri-la. As notificações no navegador ficam desativadas até você ativá-las.
</p>

<h2 id="check">Confira você mesmo</h2>
<p>
	O código-fonte do whsp é público. O <RepoLink path="docs/ARCHITECTURE.md#security-model">
		modelo de segurança
	</RepoLink>
	tem cada detalhe do que está acima, e o <RepoLink path="docs/PROTOCOL.md">protocolo</RepoLink>, a criptografia, com
	vetores de teste que todo cliente passa.
</p>
