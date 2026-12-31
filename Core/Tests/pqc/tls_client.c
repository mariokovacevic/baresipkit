#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <re.h>

struct client {
	struct tcp_conn *tcp;
	struct tls_conn *tls;
	struct tmr timeout;
	int result;
};

static void finish(struct client *c, int result)
{
	c->result = result;
	re_cancel();
}

static void established(void *arg)
{
	struct client *c = arg;

	printf("established cipher=%s\n", tls_cipher_name(c->tls));
	fflush(stdout);
	finish(c, 0);
}

static void closed(int err, void *arg)
{
	struct client *c = arg;

	fprintf(stderr, "closed err=%d\n", err);
	finish(c, 1);
}

static void timed_out(void *arg)
{
	fprintf(stderr, "timeout\n");
	finish(arg, 2);
}

int main(int argc, char **argv)
{
	struct client c;
	struct tls *tls = NULL;
	struct sa peer;
	int err;

	if (argc != 3) {
		fprintf(stderr, "usage: %s HOST PORT\n", argv[0]);
		return 64;
	}

	memset(&c, 0, sizeof(c));
	c.result = 3;

	err = libre_init();
	if (err)
		return 4;

	err = sa_set_str(&peer, argv[1], (uint16_t)atoi(argv[2]));
	if (err)
		return 5;

	err = tls_alloc(&tls, TLS_METHOD_TLS, NULL, NULL);
	if (err)
		return 6;

	tmr_init(&c.timeout);
	tmr_start(&c.timeout, 8000, timed_out, &c);

	err = tcp_connect(&c.tcp, &peer, established, NULL, closed, &c);
	if (err)
		return 7;

	err = tls_start_tcp(&c.tls, tls, c.tcp, 0);
	if (err)
		return 8;

	re_main(NULL);

	tmr_cancel(&c.timeout);
	mem_deref(c.tls);
	mem_deref(c.tcp);
	mem_deref(tls);
	libre_close();
	return c.result;
}
