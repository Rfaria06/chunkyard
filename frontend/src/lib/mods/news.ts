/**
 * Mods write what is new in Markdown. For a few lines to read, it is enough to leave out its signs, and what a stranger
 * wrote never becomes a part of the page that way.
 */
export function plain(markdown: string) {
	return markdown
		.replace(/<[^>]+>/g, '')
		.replace(/!\[[^\]]*\]\([^)]*\)/g, '')
		.replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
		.replace(/^#+\s*/gm, '')
		.replace(/^(\s*)[-*+]\s+/gm, '$1• ')
		.replace(/(\*\*|__|`)/g, '')
		.replace(/\n{3,}/g, '\n\n')
		.trim();
}
