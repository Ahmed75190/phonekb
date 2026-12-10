//go:build !windows

package main

func realInjector() Injector { return fakeInjector{func(string, ...any) {}} }
