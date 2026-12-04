import { SubmissionForm } from "@/submission/submission-form";

export default function Home() {
  return (
    <main className="mx-auto flex w-full max-w-xl flex-1 flex-col justify-center gap-6 px-4 py-8">
      <h1 className="text-2xl font-semibold">Message Delivery</h1>
      <SubmissionForm />
    </main>
  );
}
