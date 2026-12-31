"use client";

import { unstable_rethrow } from "next/navigation";
import { Component, type ReactNode } from "react";
import { PageError } from "./PageError";

type State = { error: Error | null; path?: string };

/**
 * Stands between a page that broke and a blank screen. Next's error.tsx is not used: it is a file of its own, which after a
 * deploy may be missing exactly when it is needed. Opening another page starts afresh.
 */
export class Guard extends Component<{ path: string; full?: boolean; children: ReactNode }, State> {
  state: State = { error: null, path: this.props.path };

  static getDerivedStateFromError(error: Error) {
    unstable_rethrow(error); // Next's own redirects and missing pages
    return { error };
  }

  static getDerivedStateFromProps({ path }: { path: string }, state: State): State | null {
    return path === state.path ? null : { error: null, path };
  }

  render() {
    const { error } = this.state;
    if (!error) return this.props.children;
    return this.props.full ? <main className="auth"><PageError error={error} /></main> : <PageError error={error} />;
  }
}
