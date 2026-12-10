package main

import (
	"errors"
	"strings"
)

type fakeInjector struct{ logf func(string, ...any) }

func (f fakeInjector) Text(s string) error { f.logf("INJECT text=%q", s); return nil }
func (f fakeInjector) Key(name string, mods []string) error {
	if _, ok := vkFor(name); !ok {
		return errors.New("bad key")
	}
	for _, m := range mods {
		if _, ok := modVK(m); !ok {
			return errors.New("bad mod")
		}
	}
	f.logf("INJECT key=%s mods=%s", name, strings.Join(mods, "+"))
	return nil
}
