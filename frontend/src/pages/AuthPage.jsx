import { useCallback, useEffect, useState } from 'react';
import { Navigate } from 'react-router-dom';
import CinematicIntro from '../components/auth/CinematicIntro';
import LoginForm from '../components/auth/LoginForm';
import RegisterForm from '../components/auth/RegisterForm';
import { useAuth } from '../context/AuthContext';
import useReducedMotion from '../hooks/useReducedMotion';

/**
 * The entry experience: cinematic intro, then authentication.
 *
 * The intro is shown ONCE PER SESSION, remembered in sessionStorage. A viewer
 * who mistypes a password should not sit through 35 seconds of film again, and
 * sessionStorage rather than localStorage means a genuinely new visit still
 * gets the full experience - which is the point of building it.
 *
 * After the intro the page does not cut to a login card. The final scene's
 * footage stays behind the form as a quiet, still backdrop, so the form arrives
 * inside the world the intro established rather than replacing it.
 */

const INTRO_SEEN_KEY = 'alora.introSeen';

export default function AuthPage() {
  const { isAuthenticated, loading } = useAuth();
  const reducedMotion = useReducedMotion();

  const [introDone, setIntroDone] = useState(() => {
    try {
      return sessionStorage.getItem(INTRO_SEEN_KEY) === '1';
    } catch {
      // Private modes can throw; falling back to showing the intro is the
      // better failure - worst case the viewer sees it twice.
      return false;
    }
  });
  // `/auth?mode=register` (linked from the landing page) opens on the register form.
  const [mode, setMode] = useState(() =>
    new URLSearchParams(window.location.search).get('mode') === 'register' ? 'register' : 'login');
  const [registeredEmail, setRegisteredEmail] = useState(null);
  const [formVisible, setFormVisible] = useState(false);

  const handleIntroComplete = useCallback(() => {
    try {
      sessionStorage.setItem(INTRO_SEEN_KEY, '1');
    } catch {
      /* non-fatal */
    }
    setIntroDone(true);
  }, []);

  /* The form fades up a beat after the intro clears, so the two movements read
     as a handoff rather than a collision. */
  useEffect(() => {
    if (!introDone) return undefined;
    const timer = setTimeout(() => setFormVisible(true), reducedMotion ? 30 : 260);
    return () => clearTimeout(timer);
  }, [introDone, reducedMotion]);

  // Already signed in (a restored token): skip the whole entry experience.
  if (!loading && isAuthenticated) {
    return <Navigate to="/app" replace />;
  }

  return (
    <div className="on-dark relative min-h-screen overflow-hidden bg-ink-deep">
      {/*
        The still backdrop. This is the final intro scene's own footage, held
        almost motionless behind the form - the reference recording measured
        just 0.16 luminance change per frame, and this is the same idea: depth
        without distraction. Heavily darkened so form text stays readable.
      */}
      <div className="absolute inset-0">
        <video
          className="h-full w-full object-cover"
          poster="/alora/poster/dark-particles.jpg"
          src="/alora/video/dark-particles-720.mp4"
          autoPlay
          muted
          loop
          playsInline
          disablePictureInPicture
          /* The 720p encode, not 1080p: behind an 80% scrim at low opacity the
             difference is invisible, and it is 1.5 MB cheaper. */
          style={{ opacity: 0.5, filter: 'saturate(0.65) sepia(0.25)' }}
        />
        <div className="scene-grade" />
        {/* A strong scrim. Legibility beats atmosphere on a form. */}
        <div className="absolute inset-0 bg-ink-deep/72" />
      </div>

      {/* Ambient walnut pools, echoing the candlelit library. */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -left-40 top-1/4 h-[34rem] w-[34rem]
                   animate-breathe rounded-full blur-3xl"
        style={{
          background:
            'radial-gradient(circle, rgba(92,64,51,0.18), transparent 70%)',
        }}
      />
      <div
        aria-hidden="true"
        className="pointer-events-none absolute -right-32 bottom-0 h-[26rem] w-[26rem]
                   rounded-full blur-3xl"
        style={{
          background:
            'radial-gradient(circle, rgba(43,30,23,0.35), transparent 70%)',
        }}
      />

      {/* ---- The form ---- */}
      <main
        className="relative z-10 flex min-h-screen items-center justify-center px-5 py-14 sm:px-8"
        style={{
          opacity: formVisible ? 1 : 0,
          transform: formVisible || reducedMotion ? 'none' : 'translateY(22px)',
          transition: reducedMotion
            ? 'opacity 200ms linear'
            : 'opacity 1400ms cubic-bezier(0.22,1,0.36,1), transform 1400ms cubic-bezier(0.22,1,0.36,1)',
        }}
      >
        <div className="w-full max-w-[26.5rem]">
          {/* Wordmark, small and quiet here - the intro already made the
              statement, so repeating it at hero scale would be shouting. */}
          <div className="mb-10 text-center">
            <h1 className="brand-mark text-2xl text-parchment sm:text-3xl"
                style={{ textIndent: '0.42em' }}>
              ALORA
            </h1>
            <p className="mt-3 font-sans text-[0.63rem] uppercase text-faint"
               style={{ letterSpacing: '0.3em', textIndent: '0.3em' }}>
              Discover. Borrow. Explore.
            </p>
          </div>

          <div className="card px-7 py-9 sm:px-9 sm:py-10">
            {/* Keyed on mode so the swap animates instead of mutating in place. */}
            <div key={mode} className="animate-fade-up">
              {mode === 'login' ? (
                <LoginForm
                  onSwitchToRegister={() => setMode('register')}
                  justRegisteredEmail={registeredEmail}
                />
              ) : (
                <RegisterForm
                  onSwitchToLogin={() => setMode('login')}
                  onRegistered={(email) => {
                    // Carry the email across so the member does not retype it.
                    setRegisteredEmail(email);
                    setMode('login');
                  }}
                />
              )}
            </div>
          </div>

          {registeredEmail && mode === 'login' && (
            <p className="mt-5 text-center font-sans text-sm text-sage animate-fade-up">
              Account created. Sign in to begin.
            </p>
          )}

          {/* Lets someone replay the intro - it is the product's signature, and
              hiding it forever after one viewing is a waste. */}
          {introDone && (
            <div className="mt-8 text-center">
              <button
                type="button"
                onClick={() => {
                  try {
                    sessionStorage.removeItem(INTRO_SEEN_KEY);
                  } catch {
                    /* ignore */
                  }
                  setFormVisible(false);
                  setIntroDone(false);
                }}
                className="font-sans text-[0.68rem] uppercase text-faint
                           transition-colors duration-400 hover:text-amber"
                style={{ letterSpacing: '0.16em' }}
              >
                Replay intro
              </button>
            </div>
          )}
        </div>
      </main>

      {/* Mounted last so it layers above the form, and unmounted entirely when
          done - which releases every video decoder it was holding. */}
      {!introDone && <CinematicIntro onComplete={handleIntroComplete} />}
    </div>
  );
}
