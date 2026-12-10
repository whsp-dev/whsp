<script lang="ts">
	import { resolve } from '$app/paths';
	import RepoLink from '$lib/components/site/RepoLink.svelte';
	import { legal } from '$lib/site/legal';
	import { FREE, PRO, formatEuros } from '$lib/site/plans';
	import { LICENCE } from '$lib/site/project';

	// The terms for using whsp.dev. They cover the hosted service only: the software is under its licence, which these
	// terms never narrow. The plans' limits and prices come from FREE and PRO, as the landing's do, so a new one is changed there once;
	// the others named here come from docs/PROTOCOL.md: change this page with them.
	const mail = `mailto:${legal.contact}`;
</script>

<p>
	These terms cover the hosted whsp service: the website at whsp.dev, the web app at whsp.dev/app and the relay behind
	them (together, “the service”). “We” means {legal.operator}. “You” means the person or organisation using the service.
</p>

<h2>1. Agreeing to these terms</h2>
<p>
	<strong>By creating an account on whsp.dev or using the service, you agree to these terms.</strong> If you don’t agree,
	don’t use the service. If you accept for an organisation, you confirm that you may bind it. You must be at least 16 years
	old.
</p>

<h2>2. Changes to these terms</h2>
<p>
	We may change these terms at any time by publishing a new version on this page, with a new date at the top. The
	history of every version is in the source repository. Unless the law requires otherwise, a new version applies from
	the day it is published, and using the service after that means you accept it. If you don’t accept a new version, stop
	using the service.
</p>

<h2>3. The software’s licence</h2>
<ul>
	<li>
		<strong>The licence governs the software.</strong> whsp’s source code, the CLI, the apps and the server are
		published under the licence in <RepoLink>the source repository</RepoLink> ({LICENCE}, with two additional
		permissions). whsp is source-available, not open source. Nothing in these terms limits what that licence lets you do
		with the code. These terms only cover the service we run.
	</li>
	<li>
		<strong>Companies may use the service.</strong> The licence lets anyone, companies included, use the official whsp clients,
		unchanged, with the service, for any purpose. Running whsp’s server in a company needs a separate licence.
	</li>
	<li>
		<strong>Running your own server</strong> is between you and the licence: these terms don’t apply to it, and we have no
		part in or responsibility for a server we don’t run.
	</li>
	<li>
		<strong>The name and the mark aren’t part of the licence.</strong> You may not call anything we don’t run whsp or whsp.dev,
		use the whsp mark for it, or suggest that we run, endorse or support it.
	</li>
	<li>
		<strong>Contributions:</strong> the repository doesn’t take pull requests. Bug reports and ideas are welcome as issues.
	</li>
</ul>

<h2>4. Free and Pro, run on a best-effort basis</h2>
<p>
	The service is free. Pro, sold separately (section 5), gives an account more room and nothing else. It is run by one
	person, on hardware we operate ourselves, with no guaranteed uptime, support or response time. Limits apply and may
	change, including the number of topics per account (currently {FREE.topics}), the messages an account’s topics take a
	day (currently {FREE.messagesPerDay}), the devices getting notifications per account (currently {FREE.devices}),
	message size (currently 64 KB), the messages kept per topic (currently 200), message lifetime (currently 1 to {FREE.keptHours}
	hours) and rate limits. We may close sign-up, change or remove features, or limit the service at any time.
</p>

<h2>5. Pro</h2>
<p>
	Pro costs {formatEuros(PRO.price)} a month or {formatEuros(PRO.priceYearly)} a year, and currently gives an account up to
	{PRO.topics} topics, {PRO.messagesPerDay} messages a day, messages kept up to {PRO.keptHours / 24} days and {PRO.devices}
	devices getting notifications. Stripe sells it to you as merchant of record, under its own terms, and handles payment, tax,
	invoices, renewal, cancellation and refunds; you manage the subscription with Stripe, at link.com. It renews until you cancel,
	and cancelling keeps Pro until the end of the period you paid for. A refunded payment takes back the period it paid for.
	We may change Pro’s price or limits for later periods, telling you at least 30 days ahead.
</p>
<p>
	When Pro ends, nothing is deleted. Your account goes back to Free’s limits: its {FREE.topics} oldest topics keep taking
	messages and the others are paused, refusing new messages, until you renew or delete topics.
</p>

<h2>6. Your account and your keys</h2>
<ul>
	<li>
		<strong>Only you can open your data, so only you can lose it.</strong> Your password and your recovery key never reach
		us. If you lose both, your vault and your topics are gone for good: we can’t recover, reset or decrypt them. Keep your
		recovery key somewhere safe.
	</li>
	<li>
		<strong>You are responsible for everything done with your account and your keys</strong>, including anything sent
		with a publish key (<code>whsp_pub_…</code>) you gave to a machine or a person. Keep keys secret; if one leaks,
		remove its topic.
	</li>
	<li>
		<strong>Use an email address that is yours.</strong> We don’t check it and never email you, so it can’t be used to recover
		your account: it identifies the account and nothing more.
	</li>
</ul>

<h2>7. Don’t rely on it for anything critical</h2>
<p>
	<strong>
		Notifications can arrive late, more than once, or not at all, and the service can be down without warning. Don’t use
		the service for emergencies, medical or safety alerts, alarm monitoring, or anything where a missed or late
		notification could cause injury, damage or loss.
	</strong> If a notification matters, have another way to learn the same thing.
</p>

<h2>8. What you send</h2>
<p>
	Your messages and vault are yours. We claim no rights in them beyond sealing, storing and delivering them. A sealed
	topic’s messages reach us only as ciphertext, and a webhook topic’s are sealed as they arrive and never kept as they
	were sent. We don’t review what you send, and <strong>
		you alone are responsible for its content and for having the right to send it
	</strong>.
</p>

<h2>9. What you may not do</h2>
<ul>
	<li>
		Use the service for anything illegal, or to send content that you have no right to send or that harms others, such
		as harassment or spam.
	</li>
	<li>Use it to control or coordinate malware, botnets or attacks, or to move data you have no right to take.</li>
	<li>
		Get around its limits, for example with many accounts, or resell or offer the hosted service to others as your own.
	</li>
	<li>
		Attack, overload or load-test the service, scrape it, or try to get into accounts or data that aren’t yours, except
		as section 10 allows.
	</li>
	<li>
		Break the laws on encryption that apply where you use it. whsp uses strong encryption, and following those laws is
		up to you.
	</li>
</ul>

<h2>10. Security research</h2>
<p>
	We welcome it. Test only with accounts and topics you made, never touch other people’s data, don’t degrade the service
	for others (no denial of service, no automated scanning at volume) and don’t use social engineering. Report what you
	find privately to <a class="link-quiet" href={mail}>{legal.contact}</a> and give us reasonable time to fix it before you
	publish. We won’t take legal action against research done in good faith within these rules.
</p>

<h2>11. Suspension and ending</h2>
<p>
	You can stop using the service at any time. We may suspend or delete an account, without notice, if we reasonably
	believe it breaks these terms or the law, or to protect the service or other people. We can’t read a sealed topic’s
	messages and keep no readable copy of a webhook topic’s, so we act on what we can see and on reports. We may also stop
	running the service. If we do, we’ll try to say so on whsp.dev at least 30 days ahead, where we reasonably can, and
	you can keep using whsp on a server of your own. Sections 6 to 9 and 12 to 15 continue after an account ends.
</p>

<h2>12. No warranty</h2>
<p>
	<strong>
		To the fullest extent the law allows, the service is provided “as is” and “as available”, with all its faults and
		without any warranty, express or implied, including any warranty of merchantability, fitness for a particular
		purpose, accuracy or non-infringement.
	</strong> We don’t promise that the service will be uninterrupted, on time, secure or free of errors, that any message will
	be delivered or kept, or that the service or any feature will continue to be offered. You use the service at your own risk.
</p>

<h2>13. Limit of liability</h2>
<p>
	<strong>
		To the fullest extent the law allows, we are not liable for any damage or loss arising from or connected with the
		service, these terms, or your use of or inability to use the service.
	</strong> This includes direct, indirect, incidental, special, consequential and punitive damages, and in particular: notifications
	that were late, duplicated or never delivered; loss of profit, revenue, business or goodwill; loss, corruption or exposure
	of data, including data lost because a password and a recovery key were both lost; downtime; misuse of a leaked key; and
	security incidents. This applies whatever the legal basis of the claim, even if we were told the loss was possible.
</p>
<p>
	If we are nevertheless found liable, our total liability to you, for all your claims together, is limited to EUR 5.
	This limit applies to each person separately and isn’t increased when several people bring claims together.
</p>
<p>
	Nothing in these terms limits or excludes liability that can’t be limited or excluded by law, such as liability for
	intentional harm or gross negligence, or for death or personal injury, or the rights a consumer has by law that can’t
	be waived.
</p>

<h2>14. Your responsibility to us</h2>
<p>
	If you use the service for an organisation or a business, you will compensate us for claims, losses and reasonable
	costs that arise from your use of the service in breach of these terms or of the law, including claims about what you
	sent through it.
</p>

<h2>15. Law and disputes</h2>
<p>
	These terms are governed by the law of {legal.country}, and the courts of {legal.country} decide disputes. If you are a
	consumer, this doesn’t take away the protections of the law of the country you live in that can’t be waived, or your right
	to go to court there. If part of these terms can’t be enforced, the rest still applies. These terms and the
	<a class="link-quiet" href={resolve('/privacy')}>Privacy Policy</a> are the whole agreement between us about the service.
	You can’t transfer them without our consent, and we may transfer them to whoever takes over whsp.dev.
</p>

<h2>16. Contact</h2>
<p>Write to <a class="link-quiet" href={mail}>{legal.contact}</a>.</p>
