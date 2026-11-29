import { apiBase, type Session } from './api';
import type { Level } from './game/game.ts';

type WordEvent = {
    eventId: string;
    userId: string;
    date: string;
    puzzleId: number;
    revision: number;
    retryNumber: number;
    moveIndex: number;
    wordIds: number[];
    occurredAt: string;
    type: 'WORD_COMPLETED';
};

type MoveEvent = {
    eventId: string;
    userId: string;
    date: string;
    puzzleId: number;
    retryNumber: number;
    moveIndex: number;
    fromCell: number;
    toCell: number;
    elapsedMs: number;
    occurredAt: string;
    type: 'MOVE';
};
type AnalyticsEvent = WordEvent | MoveEvent;

export type ExcitementResponse = {
    excitement: number | null;
    difficulty: number | null;
};

const QUEUE_KEY = 'orbit-analytics-v1';
let sending: Promise<void> | null = null;

function readQueue(): AnalyticsEvent[] {
    try {
        const value = JSON.parse(
            localStorage.getItem(QUEUE_KEY) || '[]'
        );

        return Array.isArray(value)
            ? value as AnalyticsEvent[]
            : [];
    } catch {
        return [];
    }
}

function writeQueue(events: AnalyticsEvent[]): void {
    try {
        localStorage.setItem(
            QUEUE_KEY,
            JSON.stringify(events.slice(-100))
        );
    } catch {
        // Depolama kullanılamazsa oyun akışını kesme.
    }
}

export function recordMove(
    level: Level, session: Session | null, retryNumber: number,
    moveIndex: number, fromCell: number, toCell: number, startedAt: number
): void {
    if (!session || !apiBase) return;
    const queue = readQueue();
    const previous = queue.filter(item => item.type === 'MOVE'
        && item.userId === session.userId && item.date === level.date
        && item.puzzleId === level.puzzleId && item.retryNumber === retryNumber)
        .reduce((latest, item) => Math.max(latest, Date.parse(item.occurredAt) || 0), startedAt);
    const now = Date.now();
    const event: MoveEvent = {
        eventId: `${session.userId}:${level.date}:${level.puzzleId}:${retryNumber}:${moveIndex}:move`,
        userId: session.userId, date: level.date, puzzleId: level.puzzleId,
        retryNumber, moveIndex, fromCell, toCell,
        elapsedMs: Math.max(0, Math.min(600_000, now - previous)),
        occurredAt: new Date(now).toISOString(), type: 'MOVE',
    };
    if (!queue.some(item => item.eventId === event.eventId)) {
        writeQueue([...queue, event]);
    }
}

export function recordCompletedWords(
    level: Level,
    session: Session | null,
    retryNumber: number,
    moveIndex: number,
    wordIds: number[]
): void {
    if (!session || !wordIds.length || !apiBase) {
        return;
    }

    const event: WordEvent = {
        eventId:
            `${session.userId}:${level.date}:` +
            `${level.puzzleId}:${level.revision}:` +
            `${retryNumber}:${moveIndex}:word`,
        userId: session.userId,
        date: level.date,
        puzzleId: level.puzzleId,
        revision: level.revision,
        retryNumber,
        moveIndex,
        wordIds,
        occurredAt: new Date().toISOString(),
        type: 'WORD_COMPLETED',
    };

    const queue = readQueue();

    if (!queue.some(item => item.eventId === event.eventId)) {
        writeQueue([...queue, event]);
    }
}

async function sendQueued(session: Session): Promise<void> {
    try {
        for (const event of readQueue()) {
            if (event.userId !== session.userId) {
                continue;
            }

            const response = await fetch(
                `${apiBase}/api/game-analytics/${event.type === 'MOVE' ? 'moves' : 'events'}`,
                {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json',
                        Authorization: `Bearer ${session.token}`,
                    },
                    body: JSON.stringify(event),
                }
            );

            // Sonuç henüz sunucuda doğrulanmamışsa olay kuyrukta kalır.
            if (response.status === 409) {
                continue;
            }

            if (!response.ok) {
                break;
            }

            writeQueue(
                readQueue().filter(
                    item => item.eventId !== event.eventId
                )
            );
        }
    } catch {
        // Ağ geldiğinde yeniden denenecek.
    }
}

export async function flushAnalytics(
    session: Session
): Promise<void> {
    if (!apiBase) {
        return;
    }

    while (sending) {
        await sending;
    }

    const current = sendQueued(session);
    sending = current;

    try {
        await current;
    } finally {
        if (sending === current) {
            sending = null;
        }
    }
}

export async function getExcitement(
    level: Level,
    session: Session,
    retryNumber: number
): Promise<ExcitementResponse> {
    const query = new URLSearchParams({
        userId: session.userId,
        date: level.date,
        puzzleId: String(level.puzzleId),
        retryNumber: String(retryNumber),
    });

    const response = await fetch(
        `${apiBase}/api/game-analytics/excitement?${query}`,
        {
            headers: {
                Authorization: `Bearer ${session.token}`,
            },
        }
    );

    if (!response.ok) {
        throw Error(
            `Heyecan puanı alınamadı (${response.status}).`
        );
    }

    return response.json() as Promise<ExcitementResponse>;
}

export async function saveExcitement(
    level: Level,
    session: Session,
    retryNumber: number,
    excitement: number,
    difficulty: number
): Promise<ExcitementResponse> {
    if (![excitement, difficulty].every(
        value =>
            Number.isInteger(value) &&
            value >= 1 &&
            value <= 5
    )) {
        throw Error('İki soruya da 1–5 arasında yanıt ver.');
    }

    const response = await fetch(
        `${apiBase}/api/game-analytics/excitement`,
        {
            method: 'PUT',
            headers: {
                'Content-Type': 'application/json',
                Authorization: `Bearer ${session.token}`,
            },
            body: JSON.stringify({
                userId: session.userId,
                date: level.date,
                puzzleId: level.puzzleId,
                retryNumber,
                excitement,
                difficulty,
            }),
        }
    );

    if (!response.ok) {
        throw Error(
            `Heyecan puanı kaydedilemedi (${response.status}).`
        );
    }

    return response.json() as Promise<ExcitementResponse>;
}
