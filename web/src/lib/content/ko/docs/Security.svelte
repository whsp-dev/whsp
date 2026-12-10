<script lang="ts">
	import TableScroll from '$lib/components/site/TableScroll.svelte';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { siteHref } from '$lib/site/href';

	// The security model in plain words. Every fact here comes from docs/ARCHITECTURE.md (Security model) and docs/PROTOCOL.md:
	// change this page with them, and with the privacy policy, which says the same for whsp.dev.
</script>

<p>
	메시지는 보내는 머신에서 봉인되고 내 기기에서만 열려요. 중간의 서버는 whsp.dev든 직접 운영하는 서버든 열 수 없는 것을
	저장하고 전달할 뿐이에요.
</p>

<h2 id="sealed">보내는 곳에서 봉인</h2>
<p>
	토픽마다 고유한 키 쌍이 있어요. <code>whsp pub</code>은 메시지가 머신을 떠나기 전에 토픽의 공개 키로 봉인해요.
	메시지를 열 수 있는 건 토픽의 비밀 키뿐이고, 이 키는 내 기기의 금고에 있어요. 서버가 받는 건 봉투예요. 어느 토픽으로
	가는지, 얼마나 긴급한지, 얼마나 보관할지, 그리고 서버가 읽을 수 없는 바이트가 담겨 있어요.
</p>

<h2 id="server">서버가 보는 것</h2>
<TableScroll label="서버가 보는 것과 절대 보지 못하는 것">
	<table>
		<thead>
			<tr><th scope="col">서버가 보는 것</th><th scope="col">절대 보지 못하는 것</th></tr>
		</thead>
		<tbody>
			<tr><td>어떤 토픽이 내 것인지(ID로)</td><td>토픽 이름</td></tr>
			<tr>
				<td>각 메시지가 도착한 시각, 크기, 우선순위, 보관 기간</td>
				<td>봉인된 토픽의 메시지 내용</td>
			</tr>
			<tr>
				<td>이메일, 각 기기가 추가된 시각과 마지막으로 활동한 시각</td>
				<td>비밀번호, 복구 키, 기기 이름</td>
			</tr>
			<tr><td>기기가 접속하는 주소</td><td>메시지나 금고를 여는 모든 키</td></tr>
		</tbody>
	</table>
</TableScroll>
<p>
	의도된 설계예요. 우선순위는 긴급한 메시지가 먼저 가도록, 보관 기간은 서버가 언제 삭제할지 알 수 있도록 바깥에 둬요.
	토픽의 타이밍이 드러내는 정보가 신경 쓰인다면 토픽을 둘로 나누세요.
</p>

<h2 id="password">비밀번호와 키</h2>
<p>
	비밀번호는 기기를 떠나지 않아요. 비밀번호는 기기에서 두 개의 키로 바뀌어요. 하나는 본인임을 증명하고, 다른 하나는 <strong>
		금고
	</strong>의 잠금을 해제해요. 금고에는 토픽 이름과 키가 암호화되어 보관돼요. 서버는 금고를 저장하지만 열 수 없어요.
	그래서 새 기기에서 로그인하면 모든 토픽을 받을 수 있어요.
</p>
<p>
	가입할 때 표시되는 <strong>복구 키</strong>로도 같은 금고를 열 수 있어요. 꼭 보관하세요. 비밀번호를 잊어버려도
	아무것도 잃지 않고 다시 들어올 수 있어요. 둘 다 없으면 저희를 포함해 아무도 금고를 열 수 없어요.
</p>
<p>
	CLI 로그인도 터미널에 비밀번호를 입력하지 않아요. <code>whsp login</code>이 링크를 보여 주고, 승인하면 로그인되어 있는
	웹 앱이 그 머신 하나에만 세션을 봉인해 줘요.
</p>

<h2 id="machines">머신용 키</h2>
<p>
	서버나 cron 작업에는 계정이 필요 없어요. 토픽의 <strong>전송 키</strong>(<code>whsp_pub_…</code>)를 주세요. 이 키로는
	그 토픽에 보내는 것 외에는 아무것도 할 수 없어요. 키가 유출되면 누군가 그 토픽에 보낼 수는 있지만, 토픽을 읽거나 다른
	일은 할 수 없어요. 토픽을 삭제하고 새로 만든 뒤 머신에 새 키를 주세요.
</p>

<h2 id="webhooks">웹훅 토픽</h2>
<p>
	URL만 호출할 수 있는 앱도 있어요. 이런 앱을 위해 토픽을 <strong>웹훅 토픽</strong>으로 만들 수 있어요. 토픽을 추가할
	때 선택하며, 이후에는 바꿀 수 없어요. 메시지는 보낸 그대로 서버에 도착하고, 서버는 도착하는 즉시 각 메시지를 봉인해
	봉인된 사본만 보관해요. 따라서 서버는 이 메시지들이 들어오는 동안 내용을 보게 되지만, 봉인된 토픽의 내용은 절대 보지
	못해요. URL을 가진 사람은 누구나 토픽에 보낼 수 있어요. 새 URL을 만들면 이전 URL은 바로 작동하지 않아요. 이런 앱도
	종단간 봉인된 상태로 유지하려면 앱 옆에서 <code>whsp bridge</code>를 실행하세요(<a
		class="link-quiet"
		href={siteHref('/docs/cli')}
	>
		CLI 사용하기
	</a>).
</p>

<h2 id="notifications">알림</h2>
<p>
	앱이 닫혀 있는 휴대폰이나 브라우저에 알리기 위해, 서버는 Apple, Google 또는 브라우저 제조사에 기기를 깨워 달라고
	요청해요. 이들은 무언가가 도착했다는 것과 그 시각만 알 수 있고, 내용은 알 수 없어요. 안에 든 메시지는 내 기기가 열
	때까지 봉인된 상태예요. 브라우저 알림은 직접 켜기 전까지 꺼져 있어요.
</p>

<h2 id="check">직접 확인하기</h2>
<p>
	whsp의 소스는 공개되어 있어요. <RepoLink path="docs/ARCHITECTURE.md#security-model">보안 모델</RepoLink>에는 위 내용의
	모든 세부 사항이, <RepoLink path="docs/PROTOCOL.md">프로토콜</RepoLink>에는 모든 클라이언트가 통과하는 테스트 벡터와
	함께 암호화 방식이 설명되어 있어요.
</p>
